# Zenetár

Családi zenelejátszó Androidra: saját zenetár, listák és online rádió. Android 8-tól működik.

## Beállítás (egyszer kell)

GitHub-repó → *Settings* → *Secrets and variables* → *Actions*: `SIGNING_KEYSTORE_BASE64` és
`SIGNING_PASSWORD`. A kulcsot őrizd meg: nélküle nem frissíthető a telepített app.

Ezután a CI minden feltöltésből kiadást készít a *Releases* oldalra.

## Tudnivalók

- A repónak nyilvánosnak kell lennie a beépített frissítőhöz. Zenefájl ne kerüljön bele.
- A telefonon talált zenék a helyükön maradnak; a bemásoltak a `Music/Zenetár` mappába kerülnek.
- A rádióadók listája a közösségi [Radio Browser](https://www.radio-browser.info) adatbázisból jön.
- A wifis feltöltés csak addig él, amíg a képernyője nyitva van, és a telefonon látható kód kell hozzá.
