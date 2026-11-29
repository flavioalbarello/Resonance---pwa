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
| Memoria | archivio zip (brani + audio + cartelle + progressi + preferenze): copia automatica in `Documenti/BassStudio`, ripristino da file |
| Più dispositivi | sincronizzazione via Wi-Fi fra telefono e tablet, senza cloud (scelta del Ghost, 29/11/2026) |
| Suono | General MIDI del telefono: basso dita/plettro, fretless, contrabbasso, piano; sintetizzatore interno come riserva |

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
| `core/Midi.kt` | brano → file MIDI (tempo già moltiplicato per la velocità di studio) |
| `core/Sync.kt` | unione simmetrica di due stati: vince la modifica più recente, le cancellazioni sono lapidi datate |
| `data/SyncProtocol.kt` | lo scambio su socket (stato, poi audio mancante); senza Android, provato sulla JVM |
| `data/WifiSync.kt` | NSD (mDNS) + server locale; ascolta solo a finestra aperta e solo dalla rete locale |
| `data/Backup.kt` | archivio zip e copia automatica in Documenti |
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

## Regole che non si toccano
- **La memoria sopravvive alle versioni.** Campi nuovi di `Song` solo con valore predefinito; JSON letto con
  `ignoreUnknownKeys`. La prova `oldSongFilesStillLoad` lo controlla. Mai cambiare `applicationId` né la chiave.
- **Una cancellazione lascia una lapide** (`deletedSongs`, `deletedFolders` nelle preferenze): senza, la
  sincronizzazione fa risorgere ciò che il Ghost ha tolto.

## Carenze note
- Una nota per volta: niente accordi né doppie corde. Niente terzine (griglia = sedicesimo).
- Trascrizione verificata su audio sintetico, **non ancora su un basso vero** separato da Moises.
- Niente import Guitar Pro. Niente tecniche (slap, ghost note, hammer-on) nella notazione.
- Le schermate sono provate in Robolectric; la prova sul telefono del Ghost manca.
- 0.1, 0.2 e 0.3 «ponte» firmate con una chiave di debug temporanea; dalla 0.3 della CI la chiave è quella di
  Resonance (impronta `efb77699…a444a36`). Il passaggio si fa una volta: archivio → disinstalla → installa → ripristina.
- Sincronizzazione: gli orologi dei due dispositivi decidono quale modifica è «più recente»; se uno è molto
  indietro, vince la versione sbagliata. Nessun codice di abbinamento: chiunque sulla stessa rete, a finestra
  aperta, potrebbe sincronizzarsi (rischio basso, dati solo musicali).
- Il suono MIDI dipende dal sintetizzatore del telefono: non ascoltato da qui.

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
