# Suoni del launcher

I suoni sono generati a runtime dal codice in `app/java/com/mg4/launcher/ui/SoundSynth.java`:
nessun file audio, campione o libreria esterna entra nell'APK. La riproduzione usa `AudioTrack`
statico con attributi `USAGE_ASSISTANCE_SONIFICATION` / `CONTENT_TYPE_SONIFICATION`, senza
richiedere il focus audio e senza modificare il volume della musica o della navigazione.

## Suoni

| Suono | Durata | Uso | Picco | RMS |
| --- | ---: | --- | ---: | ---: |
| Click moderno | 0,048 s | click dei comandi del launcher | −8,8 dBFS | −24,7 dBFS |
| Jingle moderno · blocco | 0,460 s | discesa di due note (G5 → C5) | −5,7 dBFS | −16,5 dBFS |
| Jingle moderno · sblocco | 0,600 s | salita di tre note (C5 → E5 → G5) | −5,7 dBFS | −16,6 dBFS |
| Jingle di Natale · blocco | 0,640 s | discesa G5 → E5 → C5 con campanelle di slitta | −5,7 dBFS | −16,9 dBFS |
| Jingle di Natale · sblocco | 0,720 s | motivo di Jingle Bells E–G–C–D–E con campanelle di slitta | −5,7 dBFS | −17,0 dBFS |

Misure ricavate dai WAV generati direttamente da `SoundSynth` (44,1 kHz, mono, PCM 16 bit):
nessun campione a fondo scala, DC sotto 0,0001, primi/ultimi campioni a zero. Dopo la prima
riproduzione i cinque PCM restano in memoria per circa 213 KiB.

## Licenze e provenienza

- Tutta la sintesi, gli inviluppi e le campanelle sono codice originale di questo repository.
- Il motivo di *Jingle Bells* (James Lord Pierpont, 1857) è di pubblico dominio; qui è solo una
  breve melodia sintetizzata, non una registrazione.
- L'approccio procedurale/AudioTrack prende spunto da
  [MG4Zorst](https://github.com/suchhodler-boop/MG4Zorst), che non dichiara una licenza per il
  codice dell'app: nessun codice né campione è stato copiato. I suoi starter CC0 opzionali non
  sono usati.
- La rotta audio `USAGE_ASSISTANCE_SONIFICATION` è quella predefinita («Assistance») di
  MG4Zorst per il suo motore; qui è usata senza focus audio e senza routing manuale.
- Nessun suono CC0 o di terzi è incluso.

## Blocco e sblocco

Lo stato viene letto dalla proprietà CarService `0x11403800` (`VEHICLE_LOCK`), area globale
`0x01000000`: la SystemUI originale usa `0` = porte sbloccate e `1..4` = bloccate (stessa
lettura adottata da MG4Dash). `DoorLock` ascolta i cambi con l'API eventi di
`CarPropertyManager`; se l'ascolto non è disponibile rilegge nel ciclo veicolo già attivo (2 s),
mentre con gli eventi attivi fa una rilettura di sicurezza ogni 5 s. Le transizioni sono filtrate
da `DoorLockLogic`: la prima lettura è solo il riferimento, valori sconosciuti o ripetuti non
producono suoni. I jingle tacciono in chiamata/ringtone e in marcia (cambio diverso da P o
velocità ≥ 1,5 km/h); non c'è alcun servizio sempre attivo.

Se l'infotainment è spento o il processo del launcher non è in esecuzione, l'evento non può
essere riprodotto: non è previsto un risveglio dell'unità, per non introdurre servizi o consumi
in standby.
