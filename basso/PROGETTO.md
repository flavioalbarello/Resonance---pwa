# Bass Studio — progetto (V1, 29/11/2026)

App Android per studiare il basso elettrico. **Progetto separato da Resonance**, nello stesso repository
per scelta del Ghost (29/11/2026). In futuro sarà assorbito in Resonance come **base per lo studio di altri
strumenti**: vedi «Verso Resonance» in fondo. Fino ad allora non condivide codice né dati con `android/`.

## Cosa fa
| Area | Funzione |
|---|---|
| Scrittura | Tab a 4–7 corde, accordature già pronte + corda per corda; spartito in chiave di Fa (scritto un'ottava sopra) |
| Conversione | tab → spartito: diretta. spartito → tab: Viterbi sulle posizioni (`Fretting`) |
| Audio | file di basso isolato (es. Moises) → note (YIN) → tempo → griglia a sedicesimi → brano |
| Studio | riascolto sintetico (Karplus-Strong), originale rallentato in sincrono, ripetizione continua, metronomo |
| Esercizi | 24, in tre aree (tecnica, armonia classica, modale), su 4 livelli; generati sull'accordatura e nella tonalità scelte; guida con BPM progressivi e circolo delle quinte |
| Scambio | importa tab di testo; esporta tab di testo e MusicXML (con corda/tasto) |

## Mappa
| File | Ruolo |
|---|---|
| `core/Music.kt` | altezze, grafia secondo la tonalità, accordature, durate |
| `core/Song.kt` | modello dati: `Song` → `Event` (durata in sedicesimi) → `Note` (midi, corda, tasto) |
| `core/Layout.kt` | eventi → battute, legature alle stanghette, travature |
| `core/Engraver.kt` | impaginazione → primitive pure (le disegnano Compose e `SvgWriter`) |
| `core/Fretting.kt` | diteggiatura, cambio accordatura, trasporto |
| `core/Transcriber.kt` | YIN via FFT, segmentazione, stima del tempo, quantizzazione |
| `core/Exercises.kt` | ricette degli esercizi + `Coach` (cosa fare oggi) |
| `core/Exchange.kt` | tab di testo, MusicXML |
| `core/Synth.kt` | basso sintetico + metronomo |
| `audio/` | decodifica (MediaCodec), riproduzione (AudioTrack, MediaPlayer) |
| `ui/` | Compose: libreria, editor, trascrizione, esercizi |

`core/` non dipende da Android: si prova sulla JVM. Font musicale: Bravura (SIL OFL, `app/src/main/BRAVURA_LICENSE.txt`).

## Costruire
- CI: `.github/workflows/basso.yml`, a ogni push su `basso/**`: prove → APK firmato con la chiave di Resonance
  (segreti già presenti) → artefatto `bass-studio-apk`.
- In locale: Android SDK 36, `local.properties` con `sdk.dir`, poi `./gradlew testDebugUnitTest assembleDebug`.
- Le schermate delle prove finiscono in `app/build/schermate/` (Robolectric): si guardano, non solo si contano.

## Il banco (24 prove)
- La linea suonata dal sintetizzatore torna **uguale** dalla trascrizione: altezze e durate.
- Ogni esercizio × ogni accordatura già pronta (4–7 corde) × ogni tonalità/posizione: tutto suonabile, battute complete.
- Tab di testo: andata e ritorno senza perdite; una tab «da sito» letta giusta.
- L'editor scrive davvero dal tastierino (prova sull'interfaccia).

## Carenze note
- Una nota per volta: niente accordi né doppie corde. Niente terzine (griglia = sedicesimo).
- Trascrizione verificata su audio sintetico, **non ancora su un basso vero** separato da Moises.
- Niente import Guitar Pro. Niente tecniche (slap, ghost note, hammer-on) nella notazione.
- Le schermate sono provate in Robolectric; la prova sul telefono del Ghost manca.
- Le versioni 0.1 e 0.2 sono state firmate con una chiave di debug temporanea: chi le ha installate deve
  disinstallare una volta prima di installare la prima versione della CI.

## Verso Resonance (direzione dichiarata dal Ghost, 29/11/2026; non ancora decisa nei dettagli)
*«in futuro… vorrei che questo progetto dello studio del basso fosse assorbito/implementato come base per lo
studio di altri strumenti all'interno di resonance»*. Il Ghost ha cose da chiarire prima: **non anticipare**.

Cosa è già generale e cosa è specifico del basso, per quando sarà il momento:
| Già generale | Specifico del basso, da rendere parametro |
|---|---|
| `Song`/`Event`/`Note`, durate, battute, legature | chiave (Fa), trasposizione d'ottava (+12 in `Engraver`) |
| grafia, tonalità, scale, modi, `Coach` | monofonia (un evento = una nota): chitarra e piano vogliono accordi |
| motore delle primitive + SVG | `Fretting` vale per gli strumenti a tasti; voce e fiati non hanno tab |
| trascrizione YIN (strumenti monofonici: voce, fiati) | estensione 18–79 MIDI nel rilevatore |

Quindi il passo naturale sarà un `Strumento` (chiave, trasposizione, estensione, accordatura sì/no, polifonia)
al posto delle costanti. Le forme dei dati (`Song` in JSON) sono quelle da far sopravvivere al trasloco.
Legame possibile con i pilastri: lo studio di uno strumento è VIDYA; i progressi degli esercizi sono già
tracce di **attività reale** (BPM raggiunti, sessioni), non dichiarazioni.
