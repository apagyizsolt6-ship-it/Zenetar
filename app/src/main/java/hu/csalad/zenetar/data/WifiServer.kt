package hu.csalad.zenetar.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

data class WifiState(
    val address: String? = null,
    val code: String = "",
    val received: Int = 0,
    val lastName: String = "",
    val error: String? = null
)

/**
 * Egyszerű feltöltőoldal az otthoni wifin. Csak addig fut, amíg a képernyője nyitva van,
 * és csak a telefonon látható kóddal fogad fájlt.
 */
class WifiServer(private val store: (String, Long, () -> InputStream) -> Boolean) {
    private val mutableState = MutableStateFlow(WifiState())
    val state: StateFlow<WifiState> = mutableState.asStateFlow()
    private var scope: CoroutineScope? = null
    private var socket: ServerSocket? = null
    private val wrongCodes = AtomicInteger()

    fun start() {
        stop()
        val ip = localAddress()
        if (ip == null) {
            mutableState.value = WifiState(error = "A telefon nincs wifin. Csatlakozz, majd nyisd meg újra.")
            return
        }
        val code = (100_000 + SecureRandom().nextInt(900_000)).toString()
        wrongCodes.set(0)
        val running = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = running
        running.launch {
            try {
                val server = try { ServerSocket(8080) } catch (e: IOException) { ServerSocket(0) }
                socket = server
                if (!isActive) return@launch server.close()
                mutableState.value = WifiState(address = "http://$ip:${server.localPort}", code = code)
                while (isActive) {
                    val client = server.accept()
                    launch { runCatching { client.use { handle(it, code) } } }
                }
            } catch (e: IOException) {
                if (isActive) mutableState.value = WifiState(error = "A fogadás nem indult el: ${e.message}")
            }
        }
    }

    fun stop() {
        scope?.cancel()
        runCatching { socket?.close() }
        scope = null
        socket = null
        mutableState.value = WifiState()
    }

    private fun handle(client: Socket, code: String) {
        client.soTimeout = 30_000
        val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
        val output = client.getOutputStream()
        val request = readLine(input).split(' ')
        if (request.size < 2) return
        var length = -1L
        while (true) {
            val line = readLine(input)
            if (line.isEmpty()) break
            if (line.startsWith("content-length:", ignoreCase = true)) {
                length = line.substringAfter(':').trim().toLongOrNull() ?: -1
            }
        }
        val path = request[1].substringBefore('?')
        val query = parseQuery(request[1].substringAfter('?', ""))
        when {
            request[0] == "GET" && path == "/" -> respond(output, 200, PAGE, "text/html; charset=utf-8")
            path != "/kod" && (path != "/feltoltes" || request[0] != "POST") -> respond(output, 404, "Nincs ilyen oldal.")
            wrongCodes.get() >= 10 -> respond(output, 403, "Túl sok hibás kód. Nyisd meg újra a telefonon.")
            query["kod"] != code -> {
                wrongCodes.incrementAndGet()
                respond(output, 403, "Hibás kód.")
            }
            path == "/kod" -> respond(output, 200, "Jó")
            length !in 1..MAX_BYTES -> respond(output, 400, "Üres vagy túl nagy fájl.")
            else -> {
                val name = safeFileName(query["nev"].orEmpty())
                try {
                    val body = LimitedStream(input, length)
                    val isNew = store(name, length) { body }
                    // A már meglévő zenét is végig kell olvasni, különben a böngésző hibát jelez
                    if (!isNew) body.drain()
                    if (isNew) mutableState.update { it.copy(received = it.received + 1, lastName = name) }
                    respond(output, 200, if (isNew) "Kész" else "Már megvolt")
                } catch (e: Exception) {
                    respond(output, 400, e.message ?: "Nem sikerült.")
                }
            }
        }
    }

    private fun respond(output: OutputStream, status: Int, text: String, type: String = "text/plain; charset=utf-8") {
        val body = text.toByteArray(Charsets.UTF_8)
        output.write(
            ("HTTP/1.1 $status OK\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
        )
        output.write(body)
        output.flush()
    }

    companion object {
        private const val MAX_BYTES = 1_000_000_000L

        fun readLine(input: InputStream): String {
            val line = StringBuilder()
            while (line.length < 8_192) {
                val c = input.read()
                if (c < 0 || c == '\n'.code) break
                if (c != '\r'.code) line.append(c.toChar())
            }
            return line.toString()
        }

        fun parseQuery(query: String): Map<String, String> =
            query.split('&').filter { '=' in it }.associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }

        private fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                // A mobilnet címe a számítógépről nem érhető el
                .filterNot { it.name.startsWith("rmnet") || it.name.startsWith("ccmni") || it.name.startsWith("tun") }
                .sortedByDescending { it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

        private val PAGE = """
            <!doctype html><html lang="hu"><head><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1"><title>Zenetár</title>
            <style>body{font:18px system-ui;background:#eef1f6;color:#131a2b;max-width:620px;margin:40px auto;padding:0 20px}
            input,button{font:inherit;padding:14px;border-radius:14px;border:0;box-sizing:border-box;width:100%;margin:8px 0}
            input{background:#fff}button{background:#2347c5;color:#fff;font-weight:700;cursor:pointer}
            li{margin:6px 0}</style></head><body><h1>Zenetár</h1>
            <label>Kód a telefonról<input id="k" inputmode="numeric" autocomplete="off"></label>
            <label>Zenék (egyszerre többet is kijelölhetsz)<input id="f" type="file" multiple accept=".mp3,.m4a,.aac,.flac,.ogg,.opus,.wav"></label>
            <button id="b">Küldés a telefonra</button><p id="s" role="status"></p><ul id="l"></ul>
            <script>
            const el=i=>document.getElementById(i);
            el('b').onclick=async()=>{
              const files=[...el('f').files];if(!files.length){el('s').textContent='Válassz zenéket.';return}
              const kod=encodeURIComponent(el('k').value.trim());
              try{const r=await fetch('/kod?kod='+kod);if(!r.ok){el('s').textContent=await r.text();return}}
              catch(e){el('s').textContent='A telefon nem érhető el.';return}
              el('b').disabled=true;let n=0;
              for(const f of files){
                el('s').textContent=(++n)+' / '+files.length+': '+f.name;
                const li=document.createElement('li');
                try{const r=await fetch('/feltoltes?kod='+kod+'&nev='+encodeURIComponent(f.name),{method:'POST',body:f});
                  li.textContent=f.name+' – '+await r.text();el('l').prepend(li);if(r.status==403)break;
                }catch(e){li.textContent=f.name+' – megszakadt';el('l').prepend(li)}
              }
              el('s').textContent='Vége.';el('b').disabled=false};
            </script></body></html>
        """.trimIndent()
    }
}

/** Pontosan ennyi bájtot ad vissza; ha hamarabb vége, hibát dob, így csonka zene nem marad. */
class LimitedStream(private val source: InputStream, private var left: Long) : InputStream() {
    fun drain() {
        val buffer = ByteArray(64 * 1024)
        while (read(buffer, 0, buffer.size) >= 0) Unit
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left <= 0) return -1
        val count = source.read(b, off, minOf(len.toLong(), left).toInt())
        if (count < 0) throw IOException("Megszakadt a feltöltés.")
        left -= count
        return count
    }
}
