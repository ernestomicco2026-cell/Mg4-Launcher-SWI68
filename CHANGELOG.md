# MG4 Launcher SWI68 — versioni / changelog

[Italiano](#italiano) · [English](#english)

## Italiano

#### 2.0.4
Correzioni
- I fari accesi si vedono di nuovo sulla figura dell'auto, con la voce «Luci e gomme» attiva. L'auto non distingue luci di posizione e anabbaglianti, per questo con le luci accese la figura disegna sempre i fari; gli abbaglianti restano a parte (issue #92)
- Temperatura delle gomme, se attivata: si aggiorna anche in marcia (ogni 10 secondi, ogni 5 in P). In retromarcia e con la telecamera non si legge; se l'auto non risponde per 5 volte di fila si riprova dopo un minuto, e intanto resta l'ultimo valore valido
- Il grafico dei consumi non si interrompe più a bassa velocità (in coda, a passo d'uomo). Corretto da rocchellid
- Musica USB: la copertina del brano, quando l'auto la fornisce come immagine sulla chiavetta o in memoria; altrimenti resta l'icona. Le immagini da internet non si usano e i file musicali non si aprono
- Musica USB in turco: le lettere ı, ş, ğ, İ, Ş, Ğ dei titoli e degli artisti si vedono giuste (prima uscivano ý, þ, ð). Solo con la lingua turca e la sorgente USB
- Levetta del volante: nel controllo delle funzioni niente più ✗ quando il tasto lo esegue l'auto; i tasti del volume non contano come tasti della musica. Tabella dei codici corretta nei log

#### 2.0.3
Novità
- Grafico dei consumi (Impostazioni › Home, spento di serie), a scelta: scheda «Consumi» accanto a Mappa e Media (grande, con il consumo di adesso e la media dall'accensione), nel riquadro dell'auto al posto della figura, oppure nel pannello Media sotto la musica. Scala fissa da −10 a 30 kWh/100 km, in verde l'energia recuperata, media dall'accensione; riparte da zero a ogni accensione. Idea e primo codice di rocchellid
- Chiavetta USB: l'elenco dei brani è nel pannello di destra, come le stazioni della radio. Tocca un brano per sentirlo
- MG4 Radio: se è installata (dalla 0.1.9), home e app mostrano la stessa stazione, lo stesso nome e testo, gli stessi preferiti e loghi. I tasti della radio nella home passano da lei, e il launcher la rilegge solo quando la radio si vede nella home o nella barra. Se manca o non risponde, il launcher fa come prima
- Barra in basso: nuova voce «Musica nella barra in basso: Sempre / Solo se non è già nella home» (di serie «Sempre»). Con la seconda, quando il pannello Media mostra già la musica, la barra non la ripete e i tasti del clima si distribuiscono su tutta la larghezza
- Modalità officina comune a tutte le app MG4: si attiva da Impostazioni › Sistema per 1, 3 o 7 giorni oppure da qualsiasi app MG4, e «Termina» la chiude ovunque. Un'officina della 2.0.2 ancora in corso passa da sola nella nuova
- Tema chiaro/scuro: il launcher lo comunica alle altre app MG4, che possono seguirlo

Correzioni
- Corretto un arresto del launcher all'accensione, prima dello sblocco del sistema (dalla 2.0.2).
- Corretto un arresto del launcher con la prova del tema di Halloween.
- Log: negli arresti recenti si distingue quelli della versione installata da quelli di versioni precedenti, arrivati prima di un aggiornamento
- Clima: un tocco su volante o sedili riscaldati che arriva entro 0,4 secondi da un tocco su un altro di questi tasti si ignora (il dito scivolato dal sedile al volante lo spegneva)
- Loghi delle radio: parole generiche come «Radio», «Music», «Hits» o «FM» non bastano più per prendere un logo; un «#» davanti al nome non conta. «Aggiorna» dei loghi svuota anche quelli condivisi con le altre app MG4. Il logo DAB si salva solo dopo una seconda lettura uguale
- Controlli dei tasti e del nome della radio: niente più ✗ quando l'orologio dell'auto non è ancora regolato o la radio non è ancora in onda

Studi (nessun cambiamento visibile)
- Levetta del volante: nel log si vede chi ha eseguito ogni tasto (l'auto, e in quanti millisecondi). Sulla SWI68 i tasti restano dell'auto, il launcher non manda comandi

#### 2.0.2
Novità
- Menu Guida: nuovi tasti «Abbaglianti automatici» e «Riconoscimento cartelli» (cartello del 50), dopo LKA, ACC e riscaldamento della batteria. Mostrano lo stato letto dall'auto e funzionano anche in marcia, come nell'app originale. Si possono mettere anche nei profili di guida
- Radio FM: tieni premuto ‹ o › per mezzo secondo per cercare la prossima stazione, come nella radio di serie; il tocco breve resta il salto tra le stazioni salvate
- Auto disegnata: con l'opzione delle luci accesa, si accende la luce del freno quando recuperi energia
- Frecce della temperatura sempre colorate (arancione per alzare, blu per abbassare): tolto l'interruttore
- Festa del Paese: il Paese è quello scelto per i loghi delle radio (o quello automatico). Su un'auto in italiano con regione Svizzera ora è l'Italia
- Menu Clima: «Direzione aria» ha anche «Solo parabrezza» (cambia solo la direzione: ventola e temperatura restano come sono)
- Icone nuove del ricircolo e dell'aria esterna, disegnate da rocchellid
- Media e navigazione: nuova voce «Al collegamento del telefono: Mappa» (spenta di serie, solo con MG4 Link). Quando si collega Android Auto, il pannello di destra passa alla mappa, una volta per collegamento. Idea e prova in auto di rocchellid
- Modalità officina per tutte le app: se la attivi da MG4 Store, il launcher la segue (home MG attiva, aggiornamenti e avvisi sospesi) ed esce da solo alla fine
- Media e navigazione: nuova voce «Un solo player quando il grande è occupato» (spenta di serie). Con una mappa di CarPlay, Android Auto o MG4 Link nel pannello grande, la musica resta solo nella barra in basso e la mappa usa tutta l'altezza. Se in basso al posto del player ci sono preferiti, app o comandi grandi, la striscia sotto la mappa resta

Correzioni
- Auto disegnata: l'opzione delle luci era al contrario (con l'opzione spenta i fari si vedevano lo stesso). La temperatura delle gomme ora si vede anche con l'opzione delle luci spenta
- Loghi delle radio: tolti gli abbinamenti sbagliati in 25 Paesi (per esempio Portogallo, Germania, Svezia, Grecia, Russia, Australia) e aggiunti quelli giusti per Radio Observador, Comercial, Nove3cinco, TSF, Renascença, RUM e Mega Hits. Le stazioni che trasmettono solo la frequenza restano senza logo
- Tasti del menu Guida accesi: la scritta piccola dello stato si legge meglio
- All'accensione la barra del consumo («Consumo» o «Entrambe») compare subito, vuota finché non arriva il primo valore: prima compariva solo spegnendo e riaccendendo l'opzione
- Retrocamera all'accensione: una R letta per un attimo all'avvio conta solo se confermata; il tasto Home riporta sempre il launcher, tranne con la R inserita e una telecamera a schermo
- Temperature delle gomme: in marcia resta l'ultimo valore valido (fino a 10 minuti) invece di sparire
- Loghi delle radio: niente più logo di un'altra stazione (il logo preso online vale solo con lo stesso nome; l'inizio del nome vale solo con un candidato unico); «Aggiorna» dei loghi svuota anche la cache
- «Riprendi l'audio all'accensione»: se la sorgente era in pausa allo spegnimento, resta in pausa
- App nel riquadro mappe (ABRP, Waze, Google Maps): se l'immagine resta ferma in marcia, il launcher la rianima senza riaprirla
- Home di riserva della prima configurazione di Android rimasta attiva: il launcher torna home predefinita
- Riscaldamento del sedile del guidatore: dopo un tocco su «Riconoscimento cartelli» poteva mostrare o mandare un livello sbagliato (i due comandi si confondevano). Ora sono separati

Studi (nessun cambiamento visibile)
- Quadro strumenti (secondo schermo 800×480) e tasti ★ del volante/SOS: solo letture nel log

#### 2.0.1
Novità
- Icone col tema: le app MG4 mostrano l'icona chiara con il tema chiaro e quella scura con il tema scuro (barra e elenco app). Le icone di Android Auto, CarPlay e delle altre app restano originali
- Barra in basso: le scorciatoie alle app hanno la misura dei tasti del clima; con la barra grande restano Radio e Impostazioni
- «Margini ridotti» in Aspetto e lingua (spento di serie): meno spazio intorno ai riquadri, la home riempie meglio lo schermo
- Radio: con la radio accesa, un tocco sul riquadro (fuori dai tasti) apre MG4 Radio se è installata; i preferiti scorrono con il dito senza far partire una stazione
- MG4 Energia, se installata e attiva, si apre direttamente dal riquadro dell'auto, dai tasti e dall'elenco app
- Barra laterale SAIC nascosta: resta visibile in tutte le app SAIC originali
- Menu Guida: in Impostazioni › Guida scegli quali tasti vedere e in che ordine (LKA, One Pedal, ACC, riscaldamento della batteria); profilo, modalità e recupero restano come prima
- Voce Licenza in Sistema (GNU GPL-3.0 o successive), con il testo completo leggibile senza internet
- Ingranaggio della tendina e dell'elenco app nel nuovo tasto grande, uguale in tutte le app MG4

Correzioni
- Diagnostica: retroAvvio conta solo gli eventi della versione in uso; homeRadio non segna più come cambio il nome RDS arrivato dopo o l'identificativo DAB aggiornato; verifica.avvio aspetta 60 s se all'accensione c'è ancora la prima configurazione di Android
- Telecamera delle frecce: lettura della leva riscritta da zero (stesso comportamento)

Studi (nessun cambiamento visibile)
- Abbaglianti automatici e riconoscimento dei cartelli: solo letture nel log, per preparare i tasti della prossima versione
- Android Auto e CarPlay nel riquadro mappe: nuove letture nel log per capire come farli funzionare bene

#### 2.0.0
Correzioni
- Avvio: tolta la schermata di attesa dei primi secondi. Derivava da MG4Dash e, con entrambe le app installate, può essere la causa del blocco sul logo MG segnalato da due auto. Nei primi secondi ora si vede la schermata di attesa di Android
- Altri launcher: se scegli un altro launcher come home, MG4 Launcher non si rimette al suo posto. Quando ne installi uno nuovo, la domanda di Android su quale usare resta a te. Per tornare a MG4 Launcher: Impostazioni › Sistema › *Usa come home predefinita*
- Accensione con la retromarcia inserita: se il launcher si apre prima che la marcia sia letta, si toglie da davanti alla telecamera
- Avvio sicuro: la schermata della home MG si disattiva solo se Android ha la sua schermata di attesa; altrimenti resta attiva
- Salvavita riscritto: se il launcher si chiude più volte di fila appena aperto, la home MG si riattiva da sola

#### 1.4.5
Correzioni
- Animazione di ricarica: il pacchetto in uso non viene più sostituito né cancellato mentre l'animazione è in corso; se un aggiornamento del pacchetto non riesce resta quello precedente, e un pacchetto scartato si riprova al controllo successivo
- Suoni: la voce Blocco e sblocco compare solo se l'auto legge lo stato delle porte

#### 1.4.4
Novità
- Auto della home rifatta dal modello 3D, con i quattro cerchi (16" nero, Aero 17", Luxury 18", XPower 18") già nell'immagine. Il cerchio scelto cambia subito l'immagine e viene comunicato alle altre app MG4
- Animazione di ricarica per ogni cerchio: si scarica il pacchetto del colore e del cerchio scelti (in Wi-Fi da solo, con i dati dell'auto dopo una conferma). Finché non c'è, si usa quello con il cerchio Aero 17" se è già presente
- Android Auto nel riquadro mappe tramite MG4 Link: con MG4 Link installata e un telefono Android Auto collegato la mappa compare nel riquadro. Voce in Impostazioni › Media e navigazione, accesa di serie. Con CarPlay, senza MG4 Link o se MG4 Link non risponde, il riquadro mostra la musica
- Nuova sezione Suoni: click dei comandi e suono di blocco e sblocco, entrambi spenti di serie. Il blocco delle porte viene solo letto; nessun suono in chiamata, il blocco e lo sblocco suonano solo ad auto ferma (contributo di lukeet332, PR #73)
- Gesti più fluidi: le pagine e la tendina dall'alto seguono il dito (contributo di lukeet332, PR #72)
- Icona del launcher in due versioni, scura per il tema notte e chiara per il tema giorno
- MG4 Store dentro il launcher sempre aggiornato all'ultima versione disponibile

Correzioni
- Profili di guida: un profilo automatico (accensione o telefono) non cambia ACC e TJA in marcia; il cambio arriva alla prima sosta in P, se il profilo è ancora quello attivo. Dai profili scelti a mano e dal pulsante del gruppo Guida resta immediato, mai in retromarcia
- Tasto 360: apre solo la telecamera scelta in Impostazioni › Auto › Telecamera. Se l'app scelta non si apre compare un avviso, senza aprire la telecamera originale al suo posto
- Retromarcia: i codici di marcia fuori da P, R, N e D non vengono più presi per una marcia; una retromarcia inserita subito dopo un'altra viene gestita come nuova; la telecamera chiusa dall'auto dopo la retromarcia non viene più contata alla retromarcia successiva; ricontrollo più affidabile quando l'auto chiude e riapre la telecamera
- Sicurezza della telecamera: la riparazione «una volta per accensione» segue la vera accensione dell'auto e non si ripete se il launcher si riavvia
- Stabilità: ricostruzione della home più sicura con la telecamera delle frecce attiva

#### 1.4.3
Novità
- Android Auto e CarPlay: con il telefono collegato al collegamento il riquadro di destra mostra la musica (copertina, titolo, avanzamento, comandi); a tutto schermo si aprono dall'icona nella barra o dalla scheda in alto. La visualizzazione di Android Auto e CarPlay dentro il riquadro mappe è sospesa in questa versione
- Assistenza alla guida: ACC e TJA si possono cambiare anche in marcia, dal pulsante e dai profili di guida; mai in retromarcia. Si cambia solo la modalità, il valore viene riletto dopo il comando

Correzioni
- Telecamera: una retromarcia vale come riuscita se compare una telecamera qualsiasi, anche come finestra sopra le altre app (MG4 Camera Mod, MG4 Vista). Il passaggio automatico a Originale avviene solo se per due retromarce di fila non compare nessuna telecamera. Se un'app 360 spegne di nuovo la telecamera originale, il launcher non la riaccende più e mostra un avviso; si riprova cambiando la scelta in Impostazioni › Auto. Chi aveva Originale scelta dal controllo della 1.4.2 torna ad Automatica
- Retromarcia: quando l'auto chiude la telecamera, il ritorno al launcher non viene più segnalato come errore né interrotto
- Musica: con Android Auto la barra del brano avanza correttamente invece di restare tra 0:00 e 0:02
- Tema giorno/notte: controllo ogni 10 s, al massimo un cambio al minuto; galleria con meno di 10 lux per 20 s, uscita dopo 5 s di luce. Niente più notte in pieno giorno nei parcheggi coperti
- Stabilità: corretta la chiusura del launcher all'aggiornamento dell'ora con un tema delle feste attivo

#### 1.4.2
Sicurezza
- Retromarcia: il launcher non apre e non forza mai una telecamera. In R la gestisce l'auto con la telecamera originale oppure l'app esterna scelta (MG4 Vista, MG4 Camera Mod, DriveHub). In R, nei 3 s dopo e finché è davanti una telecamera il launcher non si mette davanti e non apre app; fuori dalla R il tasto Home porta sempre al launcher
- Telecamera: una sola scelta per la retromarcia e il tasto 360 in Impostazioni › Auto (Automatica di serie, Originale, app esterne installate; «Altra app…» e «Nascosto» solo per il tasto 360). Con Originale la telecamera originale viene riattivata anche se è installata un'app esterna
- Sicurezza della telecamera: all'accensione e in P, a veicolo fermo, controlla che la telecamera sia pronta. Riattiva le parti spente dell'originale o ne avvia il servizio, una volta per accensione; se l'app esterna non compare per due retromarce di fila passa a Originale con un avviso. Interruttore «Ripara la telecamera da sola», stato e ultime riparazioni in Impostazioni › Auto, voce nel Controllo funzioni

Novità
- Temi stagionali, ognuno nel suo periodo e con il suo interruttore: Natale, Capodanno (fuochi d'artificio e anno nuovo), San Valentino, Carnevale, Pasqua (data calcolata), Halloween e festa nazionale del paese del sistema. Impostazioni › Aspetto e lingua › Temi delle feste, con «Prova» per 10 s e «Animazione che scende»
- Finestra delle novità con testi più brevi e un tono professionale

Correzioni
- Impostazioni › Aspetto e lingua non chiude più il launcher
- CarPlay e Android Auto nel riquadro: nessuna banda vuota lilla o nera sopra la mappa. Una misura nuova vale solo se due letture di fila coincidono; al cambio CarPlay ↔ Android Auto o di telefono la misura riparte

#### 1.4.1
Sicurezza
- Retromarcia: la rete di sicurezza non si arrende più dopo 3 tentativi. Finché la leva è in R e davanti non c'è una telecamera, la telecamera si rimette davanti ogni mezzo secondo, anche se Android rimette davanti il launcher (all'accensione) o un'altra app (CarPlay, Android Auto, home MG). Il launcher che torna davanti in R si toglie subito. La telecamera delle frecce si chiude appena arriva la R e non si apre in R
- Aggiornamenti: l'APK scaricato deve avere lo sha256 scritto in latest.json, altrimenti non si installa

Novità
- CarPlay e Android Auto nel riquadro mappe prendono la forma dell'immagine: la mappa sta in alto, intera, senza bande, tagli né deformazioni; sotto c'è una striscia con la musica (copertina o logo, titolo, indietro / play / avanti) e l'interruttore Mappa/Media. Se l'immagine è meno larga, la mappa usa tutta l'altezza con bande ai lati. Le app di navigazione restano a riquadro intero
- La parte utile si misura meglio: dal video di sistema e, se non torna, dai pixel (la fascia vuota in alto non si vede più). Finché non è misurata compare «Collegamento…», mai la fascia vuota. MG4Link riconosciuto e misura passata a MG4Link
- La voce si chiama «Android Auto / CarPlay nel riquadro mappe»; tolta la scelta Riempi / Intera / Allarga (non serve più)
- Tema delle feste (Impostazioni → Aspetto e lingua): Automatico di serie, dall'8 dicembre al 6 gennaio. Lucine sui pannelli, neve che scende (si ferma in marcia sopra i 5 km/h, in chiamata e in retromarcia), neve sul tetto dell'auto, alberello, barra della batteria a righe, bordo dorato, «Buone feste»
- Gesti: «Scorrimento dall'alto al centro» può aprire il clima (MG4 Clima o l'originale); ai lati resta la tendina. Vale anche sopra CarPlay e Android Auto a tutto schermo

Correzioni
- Tendina dall'alto: il riquadro Wi-Fi non sparisce più se il comando non riesce (si aprono le impostazioni Wi-Fi). Nessun riquadro sparisce per un errore
- Tendina dall'alto che a volte non scendeva: zona di partenza più alta sulla home, scorrimento breve accettato, gesto rimesso dopo un pannello di sistema
- Barra laterale SAIC: con «Nascondi sempre il dock di sistema» resta nel launcher originale; il valore scritto da altre app si conserva
- Tema giorno/notte: segue i fari in circa 5 s (prima più di un minuto), un solo passaggio all'alba e al tramonto, all'avvio parte dal tema dell'ultimo viaggio senza lampeggi, e se l'auto cambia il tema da sola il launcher non lo ribalta
- Diagnostica: permessi spiegati quando il launcher è installato come app normale, telecamera spenta da MG4 Camera Mod non più segnata come errore, errori 502 del ponte dei log non più segnati come errore
- Studio in sola lettura del quadro strumenti (schermi, zona libera, pagina, servizi dell'auto e di AllGo): solo log, niente disegnato sul quadro
- Log più puliti (permesso dei sensori delle gomme negato scritto una volta sola); compilazione: il CLAUDE.md dice da dove prendere MG4 Store; tolto un test che non valeva per questa variante

#### 1.4.0
Sicurezza
- Il launcher non si mette più sopra la telecamera della retromarcia. Prima, all'accensione, poteva aprirsi sopra MG4 Vista, la telecamera originale o le app 360 di altri. Ora non viene davanti e non apre nessuna app mentre la leva è in R, nei 3 s dopo, o con una telecamera davanti (solo i comandi toccati dall'utente funzionano fuori dalla R). Un solo elenco delle telecamere per tutto il launcher
- Rete di sicurezza: se la telecamera originale aperta resta sotto il launcher, il launcher si toglie da davanti e la riapre (al massimo 3 volte). Con un'app 360 installata aspetta 1,5 s in più, così non si aprono due telecamere una sopra l'altra
- Nuovo controllo «Telecamera mai coperta dal launcher» nella diagnostica

Novità
- Riquadro mappe: CarPlay e Android Auto lo riempiono senza bande (modo «Riempi», di serie; si taglia a destra, la colonna di sinistra resta intera). In Media e navigazione → «Adattamento nel riquadro» si può scegliere anche «Intera» (si vede tutto, con bande) o «Allarga». Regolazioni da remoto con releases/riquadro.json
- Il profilo all'accensione (o del telefono) si applica anche in marcia, per le voci che l'app originale permette in marcia. Le altre (Custom, ACC/TJA) partono da sole alla prima sosta in P. Piccolo avviso in alto
- Home: «Temperatura delle gomme» sotto la pressione, nuova voce spenta di serie

Correzioni
- CarPlay: la barra del brano non torna più a zero (Spotify)
- Diagnostica: aggiornamento letto all'ultimo tentativo riuscito, dock nascosto anche con il valore di un'altra app, ritorni nella home senza contare la ripresa all'accensione (che non cambia più la stazione se la radio è già in onda), DELETE_PACKAGES facoltativo con la spiegazione, app rapide non apribili segnalate nelle impostazioni
- Riavvii: una sola riga per il motivo dell'avvio e il riassunto dei programmi chiusi negli ultimi 10 minuti

#### 1.3.9
Correzioni
- Riquadro mappe con CarPlay e Android Auto rifatto: il video (misurato a ogni collegamento, senza la fascia vuota in alto) si riscala per riempire il riquadro con le sue proporzioni e parte dall'angolo in alto a sinistra; tutto si calcola sulla misura finale del riquadro, e i tocchi seguono la stessa strada. Prima Android Auto finiva in basso a destra sotto una zona nera
- Riquadro mappe: il pulsante per aprire a tutto schermo ora è in basso a destra (in alto lo copriva la fila di Bluetooth e Wi-Fi). Con «Tocco nel riquadro: comanda l'app» il tocco va all'app, con «apre a tutto schermo» apre come prima
- Al collegamento del telefono non si riapre più a tutto schermo per sbaglio un riquadro già partito; se il riquadro non parte, la home riprova e il log dice il motivo
- Righe del riquadro nel log scritte solo a misura ferma: niente più centinaia di righe uguali
- Riavvii: nel rapporto restano il processo e il messaggio completo del tombstone, 200 righe del registro del kernel e il motivo dell'avvio dove Android lo lascia leggere
- Retromarcia: la telecamera di riserva si apre dopo 1,5 s invece di 3

Novità
- «Nel riquadro mostra solo la mappa (senza la barra di CarPlay)» in Media e navigazione, spenta di serie
- Icona della ricarica wireless senza interruttore: compare da sola accanto a Bluetooth e Wi-Fi (home e tendina) quando il telefono si carica o c'è un avviso
- «Debug ADB» in Impostazioni → Sistema, con l'app MG4 ADB (USB e Wi-Fi, il Wi-Fi solo ad auto ferma)
- Navigatore predefinito → «Altra app…»: anche le app CarPlay / Android Auto (come MG4CPlay) e «Mostra tutte le app»
- Icone con lo stesso tratto ovunque; X e ingranaggio come modello per tutte le app MG4 (docs/modello-x-ingranaggio.md)

#### 1.3.8
Correzioni
- Android Auto nel riquadro mappe: il launcher legge dove l'app disegna davvero il video e mostra proprio quella parte, con le bande dove servono (prima: fascia nera in alto e mappa che usciva in basso e a destra); i tocchi seguono la stessa correzione
- Retromarcia: se dopo 3 s non c'è nessuna telecamera davanti, il launcher apre la telecamera originale; non riaccende ricevitori spenti da altre app, ma nel log scrive chi risponde alla R
- Gesti e tendine mai in retromarcia, durante le chiamate o sopra MG4 Vista e le altre app 360
- Riavvii inattesi: nella sezione «Causa secondo Android» le voci di un avvio precedente sono segnate come tali, e DropBox si rilegge 2 minuti dopo l'avvio (riga scatola.causaRiletta)

Novità
- Gesti accesi per tutti (bordo basso anche sopra Android Auto e CarPlay, tendina dall'alto, menu rapido): una volta sola, poi resta la scelta fatta in Impostazioni → Gesti
- Icona della ricarica wireless del telefono nella home (spenta di serie, solo sulle auto con il piatto): telefono in carica o avviso con il motivo
- «Richiudi la tendina del clima quando scende da sola» (sperimentale, spenta di serie): si chiude solo dopo che è comparsa e mai se l'hai aperta tu
- Studio della SystemUI in sola lettura per 14 giorni: stato del bootloader, tendina del clima e tendina dall'alto lette con un dumpsys mirato, accensione del clima dall'avviso del servizio

#### 1.3.7
Correzioni
- CarPlay e Android Auto nel riquadro mappe si vedono interi, senza tagli; «Apri a tutto schermo» sposta la proiezione sullo schermo principale invece di lasciarlo nero
- Elenco stazioni: il tocco fa partire proprio la stazione toccata, anche con le radio che cambiano il nome RDS di continuo; l'elenco non si rifà più sotto il dito
- Le app aperte (anche le app rapide) restano davanti: le finestre del launcher sopra le app non vengono più scambiate per il launcher, quindi Indietro galleggiante e gesti non spariscono
- Riavvii inattesi: classificazione corretta (un'auto parcheggiata non risulta più «in marcia»), l'ultima riga dell'auto viene scritta anche allo spegnimento, e il rapporto contiene la sezione «Causa secondo Android» (DropBox, last_kmsg, pstore, solo testo tecnico)
- Telecamera delle frecce più stabile: superficie nuova a ogni attivazione, nessuna pausa dopo un errore, immagine dritta, leva letta a eventi (contributo di lukeet332, PR #61)

Novità
- Tasto 360: scelta dell'app tra Automatica, 360 originale, MG4-360-Camera-App, MG4 Vista e MG4 Camera Mod (solo quelle installate); se l'app non si apre entro 3 s si apre l'originale
- Opzione «Al collegamento del telefono»: CarPlay / Android Auto a tutto schermo (di serie) oppure nel riquadro mappe
- Studi in sola lettura, per 14 giorni: finestrini, schermata clima all'accensione, SystemUI (nessun comando all'auto)

#### 1.3.6
Correzioni
- Il tasto Home non cambia mai la stazione

#### 1.3.5
Correzioni
- Il tasto Home non cambia più la stazione radio
- Icona nuova
- Luci e gomme sulla figura dell'auto (da accendere in Impostazioni)

#### 1.3.4
Correzioni
- Il dock di sistema non compare più quando apri la tendina
- Riavvii segnalati solo quando succedono davvero
- Telecamera delle frecce anche con MG4 Vista
- Meno chiamate alla radio, più stabilità
- Android Auto e CarPlay nel riquadro mappe senza deformazioni né tagli

#### 1.3.3
- Loghi, preferiti ed elenco DAB in una cartella comune con MG4 Radio
- Il tasto Radio apre MG4 Radio quando è attiva
- Riconosciute altre versioni del servizio radio

#### 1.3.2
Correzioni
- La tendina non apre più il menu laterale di sistema
- Aggiornamenti e pacchetti: subito in Wi-Fi, con i dati dell'auto chiede prima

#### 1.3.1
Correzioni
- Meteo più affidabile: chiede la posizione approssimata quando serve
- Scatola nera senza falsi allarmi a auto ferma
- Firmware vecchi: la radio si ripara ogni volta che serve, solo da fermi

#### 1.3.0
Correzioni
- **Scatola nera**: niente più falsi "riavvii inattesi". Uno spegnimento normale resta normale anche se Android scrive
  ancora qualche riga dopo; il rapporto automatico parte solo con un indizio vero (crash del sistema, o auto accesa
  nell'ultima riga). Le chiamate alla radio si scrivono solo quando cambia qualcosa, più un riassunto al minuto; nei
  file e nei log non ci sono più caratteri vuoti.
- Controllo funzioni: niente ✗ per errori di altri (crash della versione di prima, app 360 senza anteprima, internet
  assente, app rapide disinstallate, radio vecchia non ancora avviata, tasti del volante non premuti).

Novità
- **Tendina dall'alto nuova**: ora, data, meteo, icone di stato, luminosità grande e 8 riquadri (Wi-Fi, Bluetooth, dati
  mobili, hotspot, tema notte, gesto dal bordo, voce del navigatore, spegni schermo). Tocco = accende/spegne, pressione
  lunga = impostazioni. Quali e in che ordine si sceglie in Gesti; segue il dito quando la apri.
- **Meteo** accanto alla temperatura esterna, con una parola ("poco nuvoloso", "rischio ghiaccio"…). Dall'app meteo di
  serie o da Open-Meteo con una posizione approssimata che non si salva; gelo e caldo anche senza internet. Si spegne in
  Home.
- **Menu Clima a 8 tasti**: AUTO, A/C, ricircolo, direzione dell'aria, sbrinamento, lunotto, sbrinamento rapido e il
  tasto per aprire il clima.
- **Pulsanti sotto l'auto e voci del gruppo Guida**: scegli quali mostrare e in che ordine (trascinando). Nascosti tutti
  i pulsanti, l'auto prende lo spazio.
- Sulle auto con la radio vecchia, se c'è ancora MG4 Diagnostica, un avviso una volta sola per disinstallarla.

#### 1.2.3
Correzioni
- Il launcher non va più in crash all'accensione, prima dello sblocco (succedeva tre volte a ogni avvio dalla 1.2.0).
- **Scatola nera**: il launcher tiene gli ultimi eventi in una piccola memoria (al massimo 128 kB). Dopo un riavvio
  inatteso dell'infotainment manda da solo cosa è successo prima (solo con "Invio automatico dei log" acceso). Nella
  diagnostica c'è la nuova sezione "Avvio precedente".
- I crash di prima di un riavvio restano nel log (il buffer dei crash si legge per tempo, non più per numero di righe).
- La voce **Navigatore predefinito** è di nuovo proporzionata (pulsanti sotto il testo). Lo stesso per "Il tasto 360
  apre", "Riquadro accanto al clima" e "Modalità officina".
- Diagnostica senza falsi errori nei permessi: quelli di app non installate o facoltativi non contano.
- Sulle auto con firmware vecchio (R40–R59):
  - la riparazione del promemoria DAB rotto della radio è più decisa, ma si fa solo da fermi in P;
  - per 60 s dopo READY o un cambio marcia il launcher non interroga la radio da solo e rimanda i comandi automatici.
    È una misura di sicurezza, non la causa del riavvio in D (issue #4): quella resta da trovare con la scatola nera.

#### 1.2.2
- **Riscaldamento intelligente della batteria anche in marcia**, come nell'app originale (issue #37, grazie a
  **confor1max**). Stato riletto prima del comando e dopo 2 s; se l'auto non lo accetta, il messaggio lo dice. Quando è
  acceso il pulsante è tutto **rosso** (barra di ricarica, gruppo Guida, menu rapido) e sul pulsante Guida c'è un
  puntino rosso. Nuovo tasto nel **menu rapido**.
- **Telecamera degli indicatori nel riquadro auto** (PR #56 di **lukeet332**, grazie!): con la freccia il riquadro
  dell'auto sfuma nella telecamera laterale dell'app 360 e poi torna. Spenta di serie (Impostazioni → Home); la voce
  compare solo se c'è l'app 360 con l'anteprima (MG4 360 di **jamakr4**, solo per
  interoperabilità: nessun codice copiato). La telecamera originale non viene mai toccata. Nuova riga nel Controllo
  funzioni.
- **Gesto dal bordo basso**: chi l'aveva spento a mano lo trova spento (la 1.2.1 lo riaccendeva a tutti); resta acceso
  di serie per chi non l'aveva mai scelto, come sulle altre versioni.

#### 1.2.1
- Gesto dal bordo basso acceso anche per chi aggiorna (si spegne da Impostazioni → Gesti); con MG4 Swipe attiva resta
  spento da solo.
- Popup delle novità con quelle giuste della versione.
- Modulo nel quadro: la voce non compare sulle auto senza l'app del quadro (come sulle altre varianti).
- Controllo funzioni: nuova riga "Tasti ★ del volante (esclusi)".

#### 1.2.0
Correzioni
- **Radio con l'auto spenta**: se l'infotainment si sveglia da solo con l'auto spenta (per esempio in carica) non parte
  più niente. La sorgente salvata riparte solo con l'auto accesa davvero, **una volta per viaggio**, mai sopra CarPlay o
  Android Auto; il tasto Home non tocca la sorgente. Nuova opzione "Riprendi l'audio all'accensione".
- Il chip **CarPlay/Android Auto** tra le sorgenti passa solo l'audio, senza aprire la schermata.
- **App nel riquadro mappe** (ABRP, Waze…): i tocchi comandano l'app, un pulsante la apre a tutto schermo, l'app resta
  viva e se salta a tutto schermo il riquadro si chiude.
- Retromarcia: la telecamera ha 6 s per aprirsi; DriveHub Kamera conta come app 360.
- Controllo funzioni: la riga "Log" guarda l'ultimo invio vero.

Novità
- **Sezione Guida** e gruppo Guida: modalità di guida e recupero (anche in marcia), voci Custom, risposta del pedale
  del freno (prima "Pedale freno").
- **Profili di guida** (fino a 5): all'accensione, col telefono o a mano; esporta/importa su file.
- **App rapide** accanto a Mappa/Media: da 0 a 3.
- **Riscaldamento della batteria** anche nel gruppo Guida (facoltativo, nel colore caldo quando è acceso).
- **Gesto dal bordo basso** come MG4 Swipe, sopra qualunque app, anche senza il servizio di accessibilità; acceso di
  serie sulle nuove installazioni.
- **Modulo nel quadro strumenti**: consumo, potenza o pneumatici al posto della pagina Navigazione o Media.
- Idee prese da [MG4 Control](https://github.com/SliDeeN/MG4Control) di **SliDeeN** e da [MG4 Swipe](https://github.com/Tommasov/MG4_Swipe) di **Tommasov**.

#### 1.1.0
- **Riscaldamento intelligente della batteria**: prima il launcher lo mostrava al contrario (risultava attivo quando era
  spento). Ora lo stato è giusto e l'interruttore funziona. Il launcher non lo accende mai da solo.
- **Tema automatico deciso dal sole**: di giorno resta chiaro anche con i fari accesi; col sole basso i fari accesi
  anticipano la notte; dopo il tramonto è scuro.
- **Android Auto nel riquadro mappe** (Media e navigazione): Spento, dal launcher, oppure con **MG4Link** (grazie a
  **lukeet332**). Un tocco lo apre a tutto schermo; mai durante una chiamata o in retromarcia.
- **Tendina dall'alto**: Wi-Fi, Bluetooth, hotspot e dati mobili, se l'auto li lascia comandare.
- **Telecamera 360**: se c'è un'altra app 360 (MG4 360, MG4 Camera Mod) il launcher non tocca più la telecamera originale.
- **Controllo funzioni**: temperatura interna e fari che l'auto non fornisce, e l'assenza di internet, non contano più come errori.
- **Pulsante "Riscald. batteria"** tra i pulsanti di ricarica della home: ora accende e spegne (solo ad auto ferma).
- Barra del tempo che avanza anche con **Spotify**; **MG4Link** nell'elenco delle app quando è installato.
- Invio dei log più paziente con la connessione lenta; radio all'accensione che aspetta davvero il sintonizzatore pronto.

#### 1.0.9
- La telecamera 360 originale torna sempre disponibile se un'altra app l'aveva spenta.

#### 1.0.8
- **Impostazioni riordinate in 8 sezioni**: Auto, Home, Barra in basso, Ricarica, Media e navigazione, Gesti, Aspetto e
  lingua, Sistema. Prove, simulazioni, diagnostica e log stanno in **Sistema → Prove e diagnostica**.
- **Gesti dal bordo**: dal bordo basso, a sinistra torni indietro, a destra torni al launcher (o all'app scelta);
  pulsante **Indietro galleggiante**; **menu rapido** dal bordo sinistro (launcher come home, tema, LKA, One Pedal,
  Spegni la vettura). Tutto facoltativo.
- **Tendina dall'alto** del launcher, con la luminosità dello schermo.
- **LKA e One Pedal** si cambiano anche in marcia, come nell'app originale.
- **Riscaldamento intelligente della batteria** in Impostazioni → Ricarica (solo ad auto ferma).
- **Niente più domanda "Sempre / Solo questa volta"** dopo l'installazione o l'aggiornamento di un'app.
- **Tema del sistema** che non torna più in notte da solo.
- **Radio all'accensione**: con Android Auto o CarPlay come ultima sorgente si aspetta il telefono, senza far partire la
  radio sotto.
- **Animazione di ricarica**: il flusso verde solo quando passa corrente; con la ricarica programmata compare l'ora di
  inizio.
- **Riquadro media**: niente sorgente ripetuta, artista e album più grandi, barra di avanzamento che scorre con
  Android Auto, nuova sorgente **App in riproduzione** (Spotify, YouTube Music…).
- **Frecce della temperatura colorate** (a scelta, accese di serie).
- **Nomi radio illeggibili** sistemati.
- **Coda dei log** che non si blocca più.
- Prova dei fari nel Controllo funzioni: senza fari accesi risulta "non provato", non un errore.
- Grazie a chi ha segnalato: **Bootino**, **confor1max**, **Nickous** e **HeliosXenon**.

#### 1.0.7
- **Invio dei log più sicuro** (tramite server ponte).
- **Diagnostica completa**: un pulsante in Impostazioni → Sistema raccoglie e invia tutto quello che serve per
  correggere i problemi. Parte anche da sola una volta per ogni versione (a scelta, solo letture).
- **Controllo funzioni** più preciso dopo l'accensione: aspetta rete e servizi invece di segnare errori.
- **Barre di sistema** a posto durante le chiamate (grazie a **lukeet332**).
- **Copertina con CarPlay**, quando il telefono la manda.
- **Consumo istantaneo** accanto alla batteria (a scelta).
- **Animazione di ricarica** senza riquadro attorno all'auto.
- **Android Auto e radio** più affidabili all'accensione.

#### 1.0.6
- **Spegni la vettura** ora funziona (solo in P, ricontrollata prima del comando).
- **Animazione di ricarica**: pulsante **Simula ricarica**, preparazione molto più veloce e log inviato da solo alla
  prima ricarica.
- **Android Auto e CarPlay tra le sorgenti** quando il telefono è collegato, con titolo e artista.
- **Testi del brano e della stazione più grandi**.
- **Scorri in su per tornare** (facoltativo).
- **Navigatore in finestra** con l'app di navigazione scelta.
- **Direzione dell'aria, sbrinamento e lunotto** nel menu Clima (grazie a **sommistica**).
- Niente più falso errore delle stazioni nel **Controllo funzioni**.
- **Radio** più affidabile all'accensione.
- **Android Auto, chiavetta USB e radio** di nuovo regolari all'accensione (il riavvio del dongle interviene solo con
  un dongle vero).
- **Tema scuro quando i fari sono accesi** (a scelta).
- **Tendina dall'alto a schermo intero** (a scelta).
- **Scegli i 5 pulsanti** della barra di ricarica.

#### 1.0.5
- **Animazione di ricarica**: ora parte davvero quando si attacca il cavo con lo schermo acceso (prima scambiava il
  quadro acceso per READY).
- **Impostazioni**: la pagina resta al suo posto anche dopo una pausa.
- Il **pacchetto dell'animazione** si riscarica da solo quando viene aggiornato.
- **Spegni la vettura** dalle impostazioni (solo in P).
- **Riquadro auto** nascondibile.
- **Icone delle manovre** del navigatore (grazie a **sommistica**).
- **Navigatore in finestra** nel pannello mappe (sperimentale).

#### 1.0.4
- **Disinstallazione sicura** (issue #29): "Disinstalla" riaccende la home originale MG, controlla che sia davvero
  attiva e solo dopo toglie il launcher; mentre la conferma è a schermo il launcher non la rispegne più. Anche aprendo
  le impostazioni di Android la home MG si riaccende in anticipo. Per chi è già rimasto su "Smartphone starting" c'è
  la piccola app **MG4 Ripristino Home** (`releases/MG4HomeRescue-1.0.apk`), che riaccende la home originale.
- **Tema giorno/notte di tutto il sistema**: ora lo decide il launcher (scelta manuale, fari, alba/tramonto) e lo
  scrive nel sistema: Clima, MG4 Control, app MG e tendina seguono da sole. Prima, senza il launcher originale, il
  sistema restava spesso su "notte".
- **Fari letti dall'auto** (luci di posizione e anabbaglianti): fari accesi sull'auto disegnata e tema più preciso.
- **Nuova home**: Mappa/Media in basso, prima dei preferiti; FM/DAB di nuovo sotto Radio; pulsanti delle sorgenti più
  grandi, ognuno con il suo fondo. CarPlay e Android Auto solo nella barra in basso, con la loro icona originale.
- **Elenco delle stazioni** più leggibile, più in alto (accanto a FM/DAB) e a destra; solo righe intere.
- **Auto disegnata dal modello 3D**: la stessa auto dell'animazione di ricarica, nella stessa posa e con gli stessi
  colori, così il passaggio all'animazione non si nota. Restano colori, cerchi, tetto nero e fari accesi.
- **Impostazioni** (issue #33): cambiando un'opzione la pagina resta dov'era, invece di tornare in cima.
- **Disinstallare le app** (issue #26): pressione lunga sull'icona di un'app installata da te → "Disinstalla", con
  conferma. Le app di sistema, quelle MG e le nostre app sono protette.
- **Dimensione "Molto grande"** sistemata: tutte le sorgenti con la scritta, tasti della radio interi, testo della barra
  in basso non più troncato; testo, pulsanti, preferiti ed elenco crescono con la dimensione scelta.
- **Animazione di ricarica**: quando colleghi il cavo l'auto si anima (aggancio, in carica, carica finita, sgancio).
  Il pacchetto del colore scelto si scarica da solo; si può disattivare nelle impostazioni.
- **MG4 Store incluso**: alla prima accensione si installa da solo se manca, poi si aggiorna per conto suo.
- **Sorgenti audio a scelta** e **app di navigazione a scelta** (anche Google Maps, Waze, ABRP...).
- **Radio all'accensione** più affidabile: aspetta che il sintonizzatore sia pronto (fino a circa un minuto).
- **Ritorno dopo la retromarcia**: riporta davanti la finestra già aperta, senza riavviare le app (niente più richieste
  di permessi di altre app).
- Controllo funzioni con le prove "tema di sistema", "fari" e "animazione di ricarica"; log della patch Radio Fix.
- L'opzione "Ordine in alto" della 1.0.3 non serve più ed è stata tolta.

#### 1.0.3
- **Tema giorno/notte**: sulle auto dove il sistema resta sempre su "notte" il launcher se ne accorge (uiMode che non
  cambia da 12 ore di accensione e contraddice il sole) e segue i fari e l'alba/tramonto. Niente più tema notte in
  pieno giorno. La scelta manuale Giorno/Notte ha sempre la precedenza.
- **FM/DAB** di nuovo accanto ai comandi della radio, come fino alla 1.0.1, e più grande.
- **Ordine dei comandi in alto** nel riquadro destro, nuova opzione in Impostazioni → Home: "Sorgenti, poi Mappa/Media"
  (come prima) oppure "Mappa/Media, poi Sorgenti", comodo per chi usa lo schermo con la mano destra.
- **Riquadro accanto al clima** configurabile (Barra e pulsanti): Media come prima, fino a 6 preferiti del telefono da
  chiamare con un tocco, oppure fino a 6 scorciatoie alle app.
- **Radio**: l'elenco delle stazioni si aggiorna da solo dopo una ricerca e tornando dall'app Radio; se è vuoto si
  vedono i preferiti.
- **Bluetooth all'accensione**: la musica riparte solo quando il telefono è collegato davvero (fino a 30 s di attesa);
  titolo e artista arrivano prima dal telefono, poi dal sistema.
- **Temperatura interna**: Automatico / Mostra / Nascondi; se l'auto non la fornisce l'opzione sparisce da sola.
- **Controllo funzioni** in Impostazioni → Sistema: prova in sola lettura cosa funziona su questa auto (servizi,
  temperature, tema, USB, Bluetooth, stazioni, tasti al volante, aggiornamenti, log) e permette di inviare il log.
- Corretto un arresto all'apertura di un'app senza nome di attività; se l'app scelta per un pulsante non c'è più torna
  il pulsante predefinito.

#### 1.0.2
- **Tema giorno/notte** più affidabile e uguale su tutte le versioni: segue il sistema quando è affidabile,
  altrimenti i fari, altrimenti alba e tramonto calcolati senza internet. Prima di cambiare aspetta un minuto, così in
  galleria non lampeggia. La scelta manuale Giorno/Notte resta e ha la precedenza.
- **Dopo la retromarcia** si torna da soli all'app di prima (CarPlay, Android Auto anche da box o dongle, navigatore).
  Si può spegnere nelle impostazioni (Avvio e app).
- **Radio**: se all'accensione il servizio radio non è ancora pronto il launcher riprova da solo, senza errori.
  Passando alla radio dal Bluetooth la radio ora suona davvero, anche con il tasto Play.
- **Sorgente all'accensione**: riparte l'ultima sorgente usata davvero (Bluetooth, radio, USB, CarPlay/AA); se non è
  disponibile, la radio. Il passaggio al Bluetooth è più affidabile e la card media mostra comandi, titolo, artista e
  copertina quando il telefono li manda.
- **Temperatura interna** di nuovo come opzione: se l'auto non la fornisce si vede "--", mai la temperatura esterna.
- **Grafica**: la scelta FM/DAB è sotto il pulsante Radio, collegata con una linea; pressione delle gomme più grande e
  senza scritte; tasto e icona della telecamera 360 con la scritta "360°" (Video USB ha la sua icona); fari accesi
  sull'auto disegnata quando l'auto ha le luci accese; temperatura esterna compatta a sinistra; animazione più fluida
  verso la schermata App.
- **Pulsante in alto a destra** del riquadro configurabile: CarPlay/Android Auto (come prima), un'app a scelta oppure
  nessuno.
- **Limite di ricarica** in automatico solo se l'auto supporta il comando, con la scelta Automatico / Mostra / Nascondi;
  **ricarica programmata** tra i pulsanti di ricarica, sulle auto che la supportano.
- **Aggiornamenti e avvisi da remoto**: controllo automatico all'accensione e ogni 6 ore, pulsante Aggiorna anche dalla
  home, avvisi importanti e aggiornamento forzato solo ad auto ferma.

#### 1.0.1
- Il menu delle impostazioni scorre di nuovo e la sezione aggiornamenti è sempre raggiungibile

#### 1.0.0
- **Tasto Home touch dello schermo**: ora torna sempre al launcher, anche da Impostazioni auto o da un'altra app,
  senza riattivare la home MG.
- **Sblocca presa di ricarica**: nuovo pulsante sempre visibile nella barra di ricarica, con conferma prima
  dell'invio; spiega da solo se lo stato della presa non è ancora noto.
- **Icone del clima**: barra in basso e riquadri Clima/Comfort usano ora le icone ufficiali di MG4 Clima (A/C, AUTO,
  ricircolo, sedili e volante riscaldati), con colore e sfondo evidenziati secondo lo stato (acceso, caldo, spento,
  non disponibile), giorno e notte. Aggiunto il riquadro **Sbrinamento parabrezza** nel gruppo Clima.
- **Impostazioni riorganizzate** (sezioni Barra e pulsanti, Radio e loghi, Avvio e app), **unità distanza**
  configurabile, **tasto 360** che si può scegliere cosa apre, **cartella loghi personali** da USB e
  **navigatore predefinito** per il riquadro mappa.

#### 0.9.8
- **Riavvio del dongle CarPlay/AA**: non resetta più i telefoni collegati col cavo (iPhone, Android Auto). Interviene
  solo sui dongle wireless riconosciuti dal nome (es. smartlinkBox, OKBox, AAWireless, SmartBox, AutoKit) o già visti
  in una sessione con il nome del dongle; i dongle CarPlay che si presentano come iPhone vengono riconosciuti dopo la
  prima sessione. Con un telefono collegato la porta USB non si tocca. Nel log c'è il motivo di ogni esclusione.
- **Velocità**: il launcher si concede il permesso della velocità; se l'auto non lo concede non la rilegge più e lo
  scrive una sola volta nel log.
- **Certificati**: aggiunte le radici USERTrust ECC e Sectigo R46/E46 (oltre a USERTrust RSA) per loghi, aggiornamenti
  e invio dei log; nel log c'è la causa precisa degli errori di connessione.
- **Prima configurazione di Android**: se la home risulta la procedura di prima configurazione, il launcher la
  riconosce, scrive nel log lo stato della configurazione e non la tratta come la home MG.
- **Log**: nessun invio da telefoni, emulatori o firmware non riconosciuti.

#### 0.9.7
- **Schermata App**: dimensione separata per icone e testo (più grandi), da scegliere nelle impostazioni.
- **Dongle**: il log registra se il dongle ricompare dopo il reset.
- **Certificati**: aggiunta la radice di sicurezza USERTrust RSA (Sectigo) per le connessioni a GitHub.

#### 0.9.6
- **Avvio sicuro**: il launcher diventa la home del sistema e parte sempre all'accensione e col tasto Home. Si disattiva
  solo la schermata principale della home MG (il resto dell'app MG resta attivo), che torna da sola con l'officina,
  l'interruttore spento, "Disinstalla", l'apertura apposta della home MG o se il launcher si chiude 3 volte in 3
  minuti. Si spegne in Impostazioni › Sistema.
- **Avvio più affidabile**: la home MG aperta apposta non blocca più l'accensione successiva; se la home MG non
  compare il launcher si apre lo stesso; se un'altra app gli toglie l'accessibilità se la rimette; avviso se è
  installato un altro launcher.
- **Loghi radio**: Australia e Sud America (pacchetti scaricabili), e il paese si può scrivere a mano (pulsante Codice).
- **Sedili riscaldati nel riquadro Comfort**: 3 → 2 → 1 → spento come i pulsanti singoli (prima "spento" non
  restava); con la guida a destra il guidatore è a destra e ogni casella comanda il sedile che ha davanti.
- **Pannello clima di sistema**: con MG4 Clima aperto si chiude da solo appena compare.
- **CarPlay / Android Auto**: si apre con un solo tocco e ha la sua icona nella barra finché il telefono è collegato.
- **Impostazioni**: tolto lo spazio vuoto tra Riquadro auto e Barra in basso.

#### In lavorazione
- Verifica sull'auto delle indicazioni del navigatore MG.

<details>
<summary><b>Versioni precedenti</b></summary>

#### 0.9.5
- **Gruppo Guida** nella barra (icona dell'auto tra le linee della corsia): LKA, One Pedal, **assistente di guida**
  (Spento / ACC / TJA) e **sensibilità del pedale del freno** (Comfort / Medium / Sport) in un unico riquadro, solo i
  comandi che l'auto ha. Assistente e pedale si cambiano solo ad auto ferma.
- **Ricircolo a 3 stati** come l'app clima originale: Interno → Esterno → Auto, con l'icona che cambia.
- **Temperatura interna tolta**: l'auto non la manda allo schermo (il valore "ambient" era la temperatura esterna).
  Nelle impostazioni c'è la spiegazione.
- **Pagina App**: con **Modifica** si possono nascondere anche le app dell'auto, non solo quelle installate.

#### 0.9.4
- **Ventola su OFF**: l'auto non accetta la ventola a 0 e dopo un attimo la rimetteva a 1. Come nell'app originale,
  la ventola va da 1 in su e OFF ora spegne davvero il clima.

#### 0.9.3
- **Cerchi a scelta** nelle impostazioni (Auto, sotto il colore): 16″ copricerchi neri, 17″ Aero bicolore (di serie),
  18″ Luxury / Trophy e 18″ XPOWER. Si vedono sull'auto della home e nell'anteprima.
- **Temperatura esterna più affidabile**: il launcher controlla il flag di validità del firmware, come il pannello
  originale, e non mostra più valori non validi come -40°.
- **Temperatura interna nascosta**: l'auto non la fornisce con le proprietà standard. Quella chiamata "ambient" è la
  temperatura esterna, che prima con l'opzione accesa si vedeva come interna. Il launcher ora la cerca tra tutte le
  proprietà dell'auto e scrive nei log i valori trovati, per poterla aggiungere in una prossima versione.
- **Dongle CarPlay / Android Auto**: riconosciuti anche quelli che si presentano come un iPhone o un telefono Android
  (es. SmartBox). Se dopo il ritardo non parte nessuna sessione, il dispositivo viene riavviato. La porta media si
  impara anche quando il dongle è già collegato all'accensione.

#### 0.9.2
- **Radio sui firmware con servizio `RadioService.3A111`**: se nel servizio radio erano rimasti i promemoria DAB
  rovinati (creati dalle versioni prima della 0.9.1), la radio andava in crash a ogni avvio e l'infotainment si
  riavviava ogni 10–15 minuti. La riparazione automatica aspettava che il servizio radio fosse fermo, ma in crash
  continuo non lo è mai: ora, se i crash sono continui, ripara subito (al massimo un riavvio, poi il giro si ferma).
  La riparazione cancella i dati del servizio radio, quindi anche le stazioni memorizzate.
- **Popup delle novità a ogni versione**, anche per le correzioni.

#### 0.9.1
- **Radio sui firmware con servizio `RadioService.3A111`**: in questa versione del servizio radio i comandi sono
  spostati di uno rispetto alle altre; il launcher ora usa la tabella giusta per ogni versione. Finiscono i promemoria
  DAB vuoti che facevano andare in crash la radio e riavviare l'infotainment. Con un servizio radio non ancora
  conosciuto, elenco stazioni, play e loghi DAB passano dall'app Radio originale.
- **Musica online** compare solo se l'auto ha Amazon Music o Spotify.
- **Dongle CarPlay / Android Auto wireless**:
  - riconosciuto anche dal nome (OKBox, SmartBox, smartlinkBox…) e imparato durante tutte le sessioni, anche quelle che
    partono tardi;
  - **porta media**: quando, ad auto accesa, inserisci il dongle (o una chiavetta) il launcher vede quale porta USB si è
    accesa e la memorizza. Se all'accensione CarPlay/AA non parte, spegne e riaccende **solo quella porta**, come
    staccare e riattaccare il dongle; anche il pulsante *Riavvia CarPlay/AA* fa lo stesso. Con una chiavetta inserita
    non interviene; modem e altri dispositivi interni non vengono mai toccati.
- **Tasto del clima**: se è installato [MG4 Clima](https://github.com/ernestomicco2026-cell/HVAC-Clima-MG4) apre
  direttamente quello, senza far vedere per un istante l'app clima originale. Senza MG4 Clima tutto resta come prima.
- Raccolta del software radio: le versioni già analizzate non vengono più richieste.

#### 0.9
- **La home si apre da sola all'accensione**: su alcune auto (es. R69) il firmware porta la home MG davanti *dopo* il
  launcher, e prima il launcher non se ne accorgeva più. Ora, finché la home MG non è comparsa, il launcher la aspetta
  (al massimo 3 minuti) e poi torna davanti; anche *Premi Home da solo* riprova invece di fare un solo tentativo.
  Retrocamera, CarPlay/Android Auto, chiamate e la home MG aperta apposta restano come prima.
- **Niente più crash all'accensione**: prima dello sblocco del sistema le impostazioni del launcher non sono leggibili;
  ora il launcher aspetta lo sblocco invece di chiudersi 2-3 volte a ogni avvio.
- **Radio sui firmware vecchi** (servizio radio `RadioService.*`, es. R46): il launcher comanda la radio solo 30 s dopo
  l'avvio del servizio radio, altrimenti apre l'app Radio (sulla home: *Radio in avvio*). Se il servizio radio va in
  crash per un **promemoria DAB rotto** (difetto del firmware MG che può far riavviare l'infotainment in continuazione),
  il launcher lo ripara da solo cancellando i dati del servizio radio quando è fermo (al massimo 3 volte al giorno;
  sulla home: *Radio in riparazione*). I firmware recenti (R69, R73) funzionano come prima.
- **Amazon Music**: la sorgente *Musica online* riconosce Amazon Music (auto europee) oltre a Spotify. Se dopo averla
  scelta non suona nulla, per esempio al primo uso senza login, si apre l'app Amazon Music. Amazon Music c'è anche tra le App.
- **Percentuale batteria in grande** (Impostazioni → Home): inverte km e percentuale.
- **Temperatura interna/esterna e percentuale della batteria più grandi** e più chiare.
- **Disinstallazione dall'auto**: Impostazioni → Sistema → *Disinstalla MG4 Launcher*. Rimette la home MG originale e
  toglie il launcher, senza computer.
- Diagnostica: versione e profilo del servizio radio, riparazioni, app di musica e sessioni media; sulle auto con un
  servizio radio non ancora conosciuto, il launcher invia una copia di quel software al repository privato dei log, per
  poterlo analizzare.

#### 0.8.3
- **Nome delle stazioni sempre visibile**: nella lista delle stazioni e nei preferiti ci sono sempre logo, nome e
  frequenza (o DAB+), anche quando il logo c'è. Solo nella copertina grande il logo resta da solo, con il nome accanto.
- **Paese automatico dei loghi corretto**: il firmware MG usa regioni della lingua che non sono il paese dell'auto (le
  auto italiane risultavano Svizzera, quelle francesi Belgio) e scaricavano il pacchetto sbagliato. Ora il paese si
  ricava dal **fuso orario** dell'auto, poi dalla lingua del launcher e solo per ultima dalla regione; le stazioni DAB
  (codice del paese RDS) confermano la scelta o la correggono quando il fuso non basta. Chi ha scelto i paesi a mano
  li mantiene; chi era su *Automatico* riceve il pacchetto giusto al primo avvio e quello sbagliato viene tolto.
  Nella diagnostica ci sono tutte le fonti e il paese scelto.
- **Più loghi trovati**: i nomi DAB con `#` davanti (`#RTL 102.5`, `#RadioZeta`) e le varianti di RTL 102.5
  (b&s, Best, Disco, Napulè, Traffic, Caliente) usano il logo della stazione; riconosciuti anche KISSKISS, RMC, Radio Italia
  SMI, RadioItaliaLive e 105HITS. Pacchetto Italia aggiornato.

#### 0.8.2
- **Pulsanti raggruppati** nella barra: **Clima** (A/C, AUTO, ricircolo) e **Comfort** (sedili e volante riscaldati).
  Un tocco apre sopra la barra un riquadro con le caselle grandi (si chiude toccando fuori o da solo dopo pochi secondi);
  i sedili vanno spento → 1 → 2 → 3 → spento. Pressione lunga: A/C o sedile guida. Funzionano anche con la barra grande,
  che ora ha di nuovo il mini player. Si possono spegnere nelle impostazioni (*Pulsanti raggruppati*).
- **LKA** (mantenimento corsia) e **OPD** (One Pedal Drive) nella barra, con lo stato reale dell'auto: solo comando
  manuale, nessun automatismo all'avvio. Compaiono solo se l'auto li ha; si possono nascondere.
- **Pacchetti dei loghi radio per paese**: si scaricano una volta (con controllo dell'integrità) e poi funzionano senza
  internet; paese automatico o scelta di uno o più paesi, *Aggiorna* ed *Elimina* nelle impostazioni, installazione da
  chiavetta. Più nomi RDS riconosciuti. Con il logo il nome della stazione non compare.
- **Riavvio del dongle CarPlay/Android Auto** che non si collega: solo con un dongle wireless riconosciuto (mai con un
  telefono via cavo o una chiavetta), al massimo 2 tentativi per accensione, mai durante una chiamata. Attesa
  regolabile e pulsante *Riavvia CarPlay/AA* nelle impostazioni.
- Launcher più leggero: log senza le righe di sistema ripetitive, tolti testi e icone non più usati, immagini dell'auto
  più leggere (identiche), i loghi non sono più dentro l'app.

#### 0.8.1
- **CarPlay / Android Auto**: indietro, play/pausa e avanti funzionano di nuovo (anche con gli adattatori wireless):
  i comandi passano dal servizio CarPlay dell'auto, come nel launcher MG originale.
- **Radio sui firmware SWI68 più vecchi** (R46, R59): il launcher non fa più ripartire da solo il servizio radio
  dell'auto, che lì si bloccava in continuazione; se cade comunque subito dopo il collegamento il launcher smette di
  usarlo e lascia funzionare l'app Radio (nel pannello Media compare un avviso).
- Diagnostica più dettagliata: tasti CarPlay, comandi della barra (clima, sedili, fendinebbia, ricircolo) e crash dei
  servizi dell'auto nel log.

#### 0.8.0
**Novità**
- **Pulsanti di ricarica** (opzione, al posto dei riquadri sotto l'auto): limite di ricarica, corrente AC (6 A, 8 A, 16 A, Max)
  e avvia/ferma, che riconosce da solo se l'auto è collegata per caricare o per il V2L. Usano gli stessi comandi della
  pagina Gestione ricarica originale, solo con i valori ammessi dall'auto, e chiedono conferma prima di avviare o fermare.
  Spenti, lo spazio va all'auto.
- **Ricircolo** nella barra del clima (si nasconde se l'auto non lo supporta).
- **Barra grande** come opzione: pulsanti del clima più grandi, il mini player lascia il posto (la musica resta nel pannello Media).
- **Data** accanto all'ora (opzione, spenta di default), nella lingua scelta.
- Lo stato compare solo durante ricarica o V2L (tipo, potenza, tempo rimanente); tolti la scritta "Pronta" e il consumo medio.
- **Unità della pressione** pneumatici: Automatica, bar, kPa o psi.
- **Loghi radio**: pacchetto integrato, loghi scaricati salvati per sempre e riusati senza internet, cartella
  **MG4Launcher/loghi** per i tuoi (ha la priorità); il logo prende il posto del nome nella copertina.
- Pulsante **360°** con la scritta al posto dell'icona; opzione per nascondere il **retronebbia**.
- **Premi Home da solo dopo l'accensione** (spento, 5, 10, 15, 20 o 30 secondi): una volta sola, solo se c'è la home MG.
- Popup **Novità** al primo avvio dopo un aggiornamento.
- **Lingua polacca**.

**Correzioni**
- **CarPlay / Android Auto**: quando il telefono suona diventa la sorgente attiva, quindi avanti e play/pausa comandano il telefono.
- Se è installata su un'auto **SWI69** (o su un dispositivo che non è una MG4) mostra un avviso con il link alla versione giusta e non tenta collegamenti.
- Se un'app originale manca su un firmware diverso si apre la sua schermata principale; se manca del tutto il pulsante si disattiva.
- Temperatura interna: se l'auto non la fornisce non si rilegge più e l'opzione si nasconde.
- Niente più interrogazioni a un fornitore di configurazione che sulla SWI68 non esiste.
- Loghi radio senza rete: tentativi in pausa invece di migliaia di errori.
- Media appena accesa l'auto: i comandi aspettano che il servizio sia pronto.
- Home con dimensioni fisse dal primo disegno: l'auto non si rimpicciolisce più quando arriva la pressione gomme.
- Invio log: un file già presente non resta più in coda.
- Le schede Mappa e CarPlay dicono chiaramente che sono scorciatoie.

#### 0.7.4
- **Avvio all'accensione più rapido**: un servizio di accessibilità del launcher (attivato da solo, guarda solo quale
  app passa in primo piano, non legge il contenuto dello schermo) parte con il sistema, prima del segnale di avvio
  completato che arrivava dopo 30 secondi circa: appena compare la home MG il launcher torna in primo piano. Vale anche
  al risveglio dello schermo. Il controllo ogni 400 ms resta come riserva se il servizio non è attivo.
- **Usa come home predefinita** (Impostazioni → Sistema): spento, la home MG originale torna quella predefinita, anche
  all'accensione, e il launcher si usa come app normale (aggiornamenti e invio log continuano). Prima di spegnerlo
  il launcher spiega come rientrare.
- **Modalità officina** (Impostazioni → Sistema): per 1, 3 o 7 giorni l'auto usa la home MG originale, senza
  aggiornamenti né avvisi; alla scadenza (controllata all'accensione e periodicamente) il launcher torna da solo.
  Si annulla prima riaccendendo l'interruttore o, se apri il launcher durante l'officina, rispondendo alla domanda.
- Nella diagnostica: tempi di avvio (processo, accessibilità, boot, home MG, launcher), stato del servizio di
  accessibilità, home predefinita e officina.
- Restano le icone **Impostazioni Android** e **File Android** nella pagina App, arrivate con la 0.7.3.

#### 0.7.3
- Nella pagina App, in fondo alle app dell'auto, due nuove icone: **Impostazioni Android** (le impostazioni di
  sistema di Android) e **File Android** (il gestore file dell'auto: DocumentsUI, quello MediaTek o File Explorer,
  altrimenti la schermata di Android per aprire i documenti). Ogni icona compare solo se sull'auto c'è davvero.
- Le altre app di sistema di Android restano nascoste come prima.
- Nella diagnostica, la riga `app.sistema` dice se le impostazioni e il gestore file sono stati trovati.

#### 0.7.2
- **Il launcher parte all'accensione**: il firmware all'avvio apre la home MG per nome, saltando la home predefinita.
  Ora il launcher, appena l'auto si accende, controlla l'app in primo piano ogni 400 ms e, quando compare la home MG,
  si riapre da solo (al massimo 3 volte, per non entrare in conflitto con il firmware). Il controllo finisce quando il
  launcher resta in primo piano per 5 secondi, o al più tardi dopo circa un minuto.
- Non interviene se in primo piano c'è un'altra app (retrocamera, CarPlay, Android Auto, chiamata, avvisi di sistema)
  né se hai aperto apposta la home MG con *Apri la home originale MG*.
- A ogni avvio il launcher **riconferma di essere la home predefinita**, che un aggiornamento del firmware o di
  un'app di sistema può azzerare.
- Nuove voci nella diagnostica (e nei log inviati): ora del boot, dopo quanti secondi compare la home MG, se il
  launcher è stato riaperto e con quanti tentativi, stato della home predefinita.
- **Sedili riscaldati**: il pulsante segue lo stesso ciclo dell'auto e del launcher originale — primo tocco livello
  massimo (3 tacche), poi 2, 1 e spento. Prima le tacche mostravano per qualche secondo l'ordine opposto
  (1 → 2 → 3) e con tocchi rapidi si perdevano il passo: ora ogni tocco avanza di un livello partendo dall'ultimo
  mostrato, e ogni tocco arriva all'auto nell'ordine giusto.
- **Volante riscaldato**: il pulsante passa sempre da acceso a spento e viceversa, qualunque valore usi l'auto
  per "acceso".
- Nella diagnostica, per ogni sedile, il livello previsto dopo il tocco e quello letto dall'auto.
- Correzione dell'invio automatico dei log diagnostici.

#### 0.7.1
- **Nuove impostazioni**, con la stessa grafica della versione SWI69: a schermo intero, divise in cinque sezioni
  (Auto, Home, Aspetto, Guida, Sistema) con un menu a sinistra (la sezione aperta ha una barra a lato e l'icona piena);
  ogni sezione ha il suo titolo e il pulsante di chiusura, righe grandi raggruppate in schede, interruttori e scelte
  che seguono la dimensione dei comandi, uguali di giorno e di notte e con il menu a destra quando la guida è a destra.
  In fondo al menu la versione e lo stato degli aggiornamenti, con **Installa** quando ce n'è una nuova.
  La diagnostica dei servizi si apre dalla sezione Sistema.
- Nella sezione Auto un'**anteprima dell'auto** con il colore scelto; tutte le lingue visibili insieme in Aspetto.
  Il navigatore predefinito si sceglie tenendo premuto un pulsante della riga *Apri con* nella Mappa.
- **Temperatura interna** ora è un'opzione (Impostazioni → Home), spenta di default perché molte auto non forniscono
  il dato: spenta non viene nemmeno letta; accesa mostra il valore, oppure "—°" se l'auto non lo dà (mai 0°).
- **Invio automatico dei log** diagnostici, anonimo: dopo 90 secondi dall'avvio, ogni 30 minuti e con *Salva log*;
  senza rete restano in coda. Si disattiva in Impostazioni → Sistema, dove si vede anche l'ora dell'ultimo invio.
- Il popup degli aggiornamenti apre direttamente la sezione Sistema.

#### 0.7.0
- **Dimensione comandi** in Impostazioni: Normale, Grande o Molto grande. Si ingrandiscono solo i pulsanti da toccare
  (clima, A/C, AUTO, sedili, fendinebbia, scorciatoie, sorgenti, FM/DAB, stazioni, schede); testi e pannelli restano
  uguali. Con *Molto grande* il mini-player lascia il posto ai pulsanti (i comandi della musica restano nel pannello Media).
- **Posizione di guida**: come l'auto, guida a sinistra o guida a destra. Con la guida a destra la home si specchia:
  auto e clima dal lato del guidatore, temperatura all'estremo destro della barra.
- **Spazio per la spia luci del sistema**: sulle auto dove la barra di sistema mostra sempre la spia in alto a sinistra,
  il launcher lascia libero quell'angolo.

#### 0.6.3
- **Pressione pneumatici (TPMS)** ora visibile: il launcher chiede alla radio il permesso necessario per leggere i sensori.
- **Avviso discreto per i nuovi aggiornamenti**: quando su GitHub c'è una versione nuova compare in alto una piccola
  scheda con **Aggiorna** e **Più tardi**; si disattiva in Impostazioni → Aggiornamenti.

#### 0.6.2
- Percentuale della batteria **con decimali** (es. 76,6%), da attivare in Impostazioni → Visualizzazione.
- **Riscaldamento sedili** sinistro e destro (3 livelli, con tacche) e **volante riscaldato**, dopo A/C e AUTO.
- **Pressione pneumatici (TPMS)** sotto l'auto, anteriori e posteriori (ambra sotto 2,0 bar); si può nascondere.
- **Temperatura interna** sotto quella esterna.

#### 0.6.1
- Nome corretto del software: **SWI68** (non SW168). Repository rinominato in **Mg4-Launcher-SWI68**; il launcher
  passa da solo al nuovo nome per gli aggiornamenti (anche da Mg4-Launcher-SW168 e mg4-launcher).

#### 0.6.0
- **Orologio** nel riquadro della batteria, grande quanto l'autonomia; la percentuale passa accanto alla barra.
- **Fendinebbia** nella barra in basso: retronebbia sempre, anteriori se l'auto li ha (stessi comandi della barra
  di stato originale); icona verde / ambra quando sono accesi.
- **Clima più grande e più comodo in guida**: temperatura e ventola con pulsanti grandi, nuovi pulsanti **A/C**,
  **AUTO** con lo stato acceso/spento; mini-player più compatto.
- **Indicatori in alto a destra**: Bluetooth (acceso / collegato), Wi-Fi (con intensità) e rete mobile della T-Box
  (2G / 3G / 4G con le tacche), letti come la barra di stato originale.
- Media: con il telefono collegato le sorgenti non scelte mostrano solo l'icona, per lasciare spazio agli indicatori.

#### 0.5.0
- **Multilingua**: italiano, inglese, spagnolo, tedesco, portoghese, francese e turco. Nuova voce **Lingua** nelle
  impostazioni: *Automatica* segue la lingua di sistema dell'auto (e si aggiorna da sola), oppure una lingua a scelta.
- **Mappa**: riquadro *Dove andiamo?* ridisegnato, con barra *Cerca una destinazione*, navigatore predefinito
  indicato sotto il titolo, riquadri **Casa** / **Lavoro** e riga **Apri con** più leggibile.
- **Radio**: schermata riadattata (copertina e comandi proporzionati) ed **elenco delle stazioni trovate** sulla banda
  attuale, con loghi; la stazione in onda è evidenziata e resta in vista.
- Repository rinominato in **Mg4-Launcher-SW168** (oggi **Mg4-Launcher-SWI68**): il launcher passa da solo al nuovo nome per gli aggiornamenti.
  Download degli aggiornamenti più robusto (segue lo spostamento del repository, riprova da raw.githubusercontent.com).
- Chi ha la 0.4.x: installa questa versione con `adb install -r -f` (la 0.4.x cerca ancora il vecchio nome).

#### 0.4.1
- "Ricarica fino a" corretto: l'auto restituisce un codice (5 = 80%), ora convertito in percentuale; anche la tacca
  del limite sulla barra della batteria è nel punto giusto.
- Consumo: ora è la **media degli ultimi 50 km**, come la pagina Energia dell'auto, invece del valore dell'ultimo km.
  In Diagnostica ci sono anche gli altri valori di consumo dell'auto, per il confronto.
- Log più leggibile: corrente e tensione non riempiono più gli eventi; niente più tentativo di scrivere in Download.
- **V2L** cliccabile: apre direttamente la scheda Scarica (presa esterna) della gestione energia.
- Release su GitHub: l'APK viene allegato in automatico (GitHub Actions) quando si pubblica la release.

#### 0.4.0
- Aggiornamenti dalle impostazioni: l'APK non viene più salvato in un file temporaneo ma va direttamente
  all'installazione (installazione interna come `adb install -r -f`); download di riserva da raw.githubusercontent.com
  e messaggi d'errore precisi (download o installazione).
- Impostazioni → Diagnostica: pulsante **Salva log** (anche su chiavetta USB).
- Media: un pulsante per ogni sorgente al posto delle frecce ‹ RADIO ›; riquadro più grande, comandi più grandi;
  **FM / DAB** ora funzionanti (riprendono l'ultima stazione ascoltata su quella banda); tolto AM.
- Tolto il pulsante App nella barra in basso e la freccia nella pagina App: si passa scorrendo.
- Nuova icona a ingranaggio per Impostazioni (barra in basso e app) e per le impostazioni del launcher.

#### 0.3.1
- Radio: il pulsante play/pausa ora mostra lo stato reale e la radio riparte dopo la pausa
  (pausa e ripresa come nella home originale).
- Navigatore: riga **Apri con** nel pannello Mappa (MG, CarPlay/Android Auto, Waze/Google Maps installati)
  e scelta del **navigatore predefinito** nelle impostazioni (Automatico = telefono se collegato, altrimenti MG).
- README in italiano e inglese.

#### 0.3.0
- Nuova icona Telecamera 360°, nella barra in basso e tra le app.
- Temperatura esterna accanto allo stato di ricarica.
- Home e App a scorrimento orizzontale.
- Tolto il colore d'accento: pulsanti e icone hanno tutti lo stesso colore. Tolte le scritte superflue.
- Media: radio di default, riquadro ridisegnato, preferiti FM/DAB con i loghi delle stazioni
  (DAB dalla stazione, FM da radio-browser.info, altrimenti iniziali).
- Navigatore: il launcher riceve le notifiche del servizio di navigazione come la home originale.
- Diagnostica su logcat e su file. Tolto il campo del token (repository pubblico).

#### 0.2.0
- Schermo intero; avvio all'accensione come la home originale.
- Radio riconosciuta correttamente; pannello Mappa aggiornato all'avvio della guida, con prossima manovra.
- Temperatura senza rimbalzo al primo tocco; controllo della ventola nella barra in basso.
- Scelta delle app installate da mostrare (**Modifica**); aggiornamenti da GitHub dalle impostazioni.

#### 0.1.0 — prima versione
- Home in stile Tesla: autonomia, percentuale, barra batteria, stato di ricarica e V2L; MG4 ricolorabile.
- Schede Mappa, Media e CarPlay/Android Auto; barra in basso con clima, mini-player e scorciatoie.
- Griglia App con le app installate aggiunte in automatico; tema automatico, notte o giorno; Diagnostica.

</details>

## English

#### 2.0.4
Fixes
- Headlights that are on show up again on the car figure, with the "Lights and tyres" option on. The car does not tell side lights and low beam apart, so with the lights on the figure always draws the headlights; high beam stays separate (issue #92)
- Tyre temperature, if turned on: it now also updates while driving (every 10 seconds, every 5 in P). It is not read in reverse or with the camera on; if the car does not answer 5 times in a row it tries again after a minute, and meanwhile the last valid value stays
- The consumption chart no longer breaks off at low speed (in traffic, at walking pace). Fixed by rocchellid
- USB music: the track cover, when the car provides it as a picture on the stick or in memory; otherwise the icon stays. Pictures from the internet are not used and music files are never opened
- USB music in Turkish: the letters ı, ş, ğ, İ, Ş, Ğ in titles and artists now show correctly (before they came out as ý, þ, ð). Only with the Turkish language and the USB source
- Steering-wheel lever: no more ✗ in the function check when the key is carried out by the car; the volume keys no longer count as music keys. Code table corrected in the logs

#### 2.0.3
New
- Consumption chart (Settings › Home, off by default), your choice: a "Consumption" tab next to Map and Media (large, with current consumption and the average since power-on), in the car tile instead of the car figure, or in the Media panel under the music. Fixed scale from −10 to 30 kWh/100 km, recovered energy in green, average since power-on; it starts again from zero at every power-on. Idea and first code by rocchellid
- USB stick: the track list is in the right panel, like the radio stations. Tap a track to play it
- MG4 Radio: when it is installed (0.1.9 or later), the home screen and the app show the same station, name and text, the same favourites and logos. The radio buttons on the home screen go through it, and the launcher reads it again only while the radio is visible on the home screen or in the bar. If it is missing or does not answer, the launcher works as before
- Bottom bar: new "Music in the bottom bar: Always / Only if not already on the home screen" entry (default "Always"). With the second choice, when the Media panel already shows the music, the bar does not repeat it and the climate buttons spread across the full width
- Service mode shared by all MG4 apps: turn it on from Settings › System for 1, 3 or 7 days or from any MG4 app, and "End" closes it everywhere. A 2.0.2 workshop mode still running moves to the new one by itself
- Light/dark theme: the launcher shares it with the other MG4 apps, which can follow it

Fixes
- Fixed a launcher crash at power-on, before the system is unlocked (since 2.0.2).
- Fixed a launcher crash when previewing the Halloween theme.
- Log: recent crashes now tell those of the installed version apart from those of earlier versions, from before an update
- Climate: a tap on the heated steering wheel or seats that comes within 0.4 seconds of a tap on another of these buttons is ignored (a finger sliding from the seat to the wheel used to switch it off)
- Radio logos: generic words such as "Radio", "Music", "Hits" or "FM" are no longer enough to pick a logo; a "#" in front of the name does not count. "Update" for logos also clears the ones shared with the other MG4 apps. The DAB logo is saved only after a second identical read
- Button and radio-name checks: no more ✗ when the car clock is not set yet or the radio is not on air yet

Studies (no visible change)
- Steering-wheel lever: the log shows who carried out each key press (the car, and in how many milliseconds). On the SWI68 the keys stay with the car, the launcher sends no commands

#### 2.0.2
New
- Drive menu: new "Auto high beam" and "Traffic sign recognition" buttons (speed sign 50), after LKA, ACC and battery heating. They show the state read from the car and also work while driving, as in the original app. They can also be added to drive profiles
- FM radio: hold ‹ or › for half a second to seek the next station, as in the stock radio; a short tap still jumps between saved stations
- Car figure: with the lights option on, the brake light comes on while regenerating
- Temperature arrows always coloured (orange to raise, blue to lower): the switch is gone
- National holiday: the country is the one chosen for radio logos (or the automatic one). On a car in Italian with the region set to Switzerland it is now Italy
- Climate menu: "Airflow direction" now also has "Windscreen only" (it changes only the direction: fan and temperature stay as they are)
- New recirculation and outside-air icons, drawn by rocchellid
- Media and navigation: new "When the phone connects: Map" entry (off by default, only with MG4 Link). When Android Auto connects, the right panel switches to the map, once per connection. Idea and in-car test by rocchellid
- Workshop mode for all apps: if you turn it on from MG4 Store, the launcher follows it (MG home active, updates and notices paused) and leaves it by itself at the end
- Media and navigation: new "One player only when the big panel is busy" option (off by default). With a CarPlay, Android Auto or MG4 Link map in the big panel, the music stays only in the bottom bar and the map uses the full height. If favourites, apps or large controls take the player's place in the bottom bar, the strip under the map stays

Fixes
- Car figure: the lights option worked the wrong way round (headlights showed even with the option off). Tyre temperature now shows even with the lights option off
- Radio logos: wrong matches removed in 25 countries (for example Portugal, Germany, Sweden, Greece, Russia, Australia) and correct ones added for Radio Observador, Comercial, Nove3cinco, TSF, Renascença, RUM and Mega Hits. Stations that broadcast only the frequency stay without a logo
- Drive menu buttons that are on: the small state text is easier to read
- At start-up the consumption bar ("Consumption" or "Both") appears straight away, empty until the first value arrives: before, it appeared only after switching the option off and on
- Rear camera at start-up: a reverse gear read for a moment at boot counts only if confirmed; the Home button always brings the launcher back, except with reverse engaged and a camera on screen
- Tyre temperatures: while driving the last valid value stays (up to 10 minutes) instead of disappearing
- Radio logos: no more logo of another station (an online logo counts only with the same name; the start of the name counts only with a single candidate); "Update" for logos also clears the cache
- "Resume audio at power-on": if the source was paused at switch-off, it stays paused
- App in the map panel (ABRP, Waze, Google Maps): if the picture freezes while driving, the launcher wakes it up without reopening it
- Android set-up fallback home left active: the launcher becomes the default home again
- Driver seat heating: after a tap on "Traffic sign recognition" it could show or send a wrong level (the two commands got mixed up). They are now kept apart

Studies (no visible change)
- Instrument cluster (second 800×480 screen) and steering-wheel ★ keys/SOS: read-only log lines

#### 2.0.1
New
- Theme-aware icons: MG4 apps show their light icon with the light theme and the dark one with the dark theme (bar and app list). Android Auto, CarPlay and other apps keep their original icons
- Bottom bar: app shortcuts are the same size as the climate buttons; the large bar keeps Radio and Settings
- "Reduced margins" in Look and language (off by default): less space around the panels, so the home fills the screen better
- Radio: with the radio on, a tap on the panel (outside the buttons) opens MG4 Radio if it is installed; favourites scroll with your finger without starting a station
- MG4 Energy, if installed and active, opens directly from the car panel, the buttons and the app list
- Hidden SAIC side bar: it stays visible in all original SAIC apps
- Drive menu: in Settings › Driving choose which buttons to show and in what order (LKA, One Pedal, ACC, battery heating); profile, mode and regeneration stay as before
- License entry in System (GNU GPL-3.0 or later), with the full text readable offline
- The gear of the top panel and of the app list uses the new large button, the same in all MG4 apps

Fixes
- Diagnostics: retroAvvio only counts events of the version in use; homeRadio no longer reports a late RDS name or an updated DAB identifier as a station change; verifica.avvio waits 60 s if Android's first-time setup is still there at start-up
- Indicator camera: turn-signal lever reading rewritten from scratch (same behaviour)

Studies (no visible change)
- Automatic high beam and traffic sign recognition: read-only log lines, to prepare the buttons of the next version
- Android Auto and CarPlay in the map panel: new log lines to understand how to make them work well

#### 2.0.0
Fixes
- Start-up: the waiting screen of the first seconds has been removed. It was derived from MG4Dash and, with both apps installed, it may be the cause of the freeze on the MG logo reported on two cars. Android's own waiting screen is now shown during the first seconds
- Other launchers: if you choose another launcher as home, MG4 Launcher does not take its place back. When you install a new one, Android's question about which one to use is left to you. To go back to MG4 Launcher: Settings › System › *Use as default home*
- Starting with reverse engaged: if the launcher opens before the gear is read, it moves away from in front of the camera
- Reliable start: the MG home screen is turned off only if Android has its own waiting screen; otherwise it stays on
- Crash safeguard rewritten: if the launcher closes several times in a row right after opening, the MG home turns back on by itself

#### 1.4.5
Fixes
- Charging animation: the package in use is no longer replaced or deleted while the animation is running; if a package update fails the previous one is kept, and a discarded package is retried at the next check
- Sounds: the Lock and unlock option appears only if the car reports the door lock state

#### 1.4.4
New
- Home screen car redrawn from the 3D model, with the four wheel designs (black 16", Aero 17", Luxury 18", XPower 18") built into the image. The chosen wheel changes the image at once and is shared with the other MG4 apps
- Charging animation for each wheel design: the package for the chosen colour and wheel is downloaded (automatically on Wi-Fi, after confirmation on the car's mobile data). Until it is available, the Aero 17" package is used if already present
- Android Auto in the map panel via MG4 Link: with MG4 Link installed and an Android Auto phone connected the map appears in the panel. Option in Settings › Media and navigation, on by default. With CarPlay, without MG4 Link or if MG4 Link does not respond, the panel shows the music
- New Sounds section: control clicks and lock/unlock sound, both off by default. The door lock is only read; no sounds during calls, lock and unlock play only with the car stationary (contribution by lukeet332, PR #73)
- Smoother gestures: pages and the top panel follow your finger (contribution by lukeet332, PR #72)
- Launcher icon in two versions, dark for the night theme and light for the day theme
- MG4 Store built into the launcher always at the latest available version

Fixes
- Driving profiles: an automatic profile (ignition or phone) does not change ACC and TJA while driving; the change is applied at the first stop in P, if that profile is still active. From manually selected profiles and the Drive group button it stays immediate, never in reverse
- 360 button: opens only the camera chosen in Settings › Car › Camera. If the chosen app does not open a notice appears, without opening the original camera instead
- Reverse: gear codes other than P, R, N and D are no longer taken as a gear; a reverse engaged right after another is handled as a new one; a camera closed by the car after reversing is no longer counted for the next reverse; more reliable re-check when the car closes and reopens the camera
- Camera safety: the "once per ignition" repair follows the car's real ignition and is not repeated if the launcher restarts
- Stability: safer home screen rebuild with the indicator camera active

#### 1.4.3
New
- Android Auto and CarPlay: with the phone connected on connection the right panel shows the music (cover, title, progress, controls); they open full screen from the bar icon or the tab at the top. Android Auto and CarPlay inside the map panel are suspended in this version
- Driver assistance: ACC and TJA can also be changed while driving, from the button and from the driving profiles; never in reverse. Only the mode changes, and the value is read back after the command

Fixes
- Camera: a reverse counts as answered if any camera appears, also as a window above the other apps (MG4 Camera Mod, MG4 Vista). The automatic switch to Original only happens if no camera appears for two reverses in a row. If a 360 app turns the original camera off again, the launcher no longer re-enables it and shows a notice; it tries again when the choice is changed in Settings › Car. Users with Original chosen by the 1.4.2 check go back to Automatic
- Reverse: when the car closes the camera, the return to the launcher is no longer reported as an error or interrupted
- Music: with Android Auto the track bar now moves forward instead of staying between 0:00 and 0:02
- Day/night theme: checked every 10 s, at most one change per minute; tunnel below 10 lux for 20 s, exit after 5 s of light. No more night theme in broad daylight in covered car parks
- Stability: fixed the launcher closing when the time is updated with a holiday theme active

#### 1.4.2
Safety
- Reverse: the launcher never opens or forces a camera. In R the camera is handled by the car with the original camera or by the chosen external app (MG4 Vista, MG4 Camera Mod, DriveHub). In R, in the 3 s after it and while a camera is in front, the launcher does not come to the front and does not open apps; outside R the Home key always goes to the launcher
- Camera: a single choice for reverse and the 360 key in Settings › Car (Automatic by default, Original, installed external apps; «Other app…» and «Hidden» only for the 360 key). With Original the original camera is re-enabled even when an external app is installed
- Camera safety: at start-up and in P, with the car stopped, it checks that the camera is ready. It re-enables disabled parts of the original camera or starts its service, once per start-up; if the external app does not appear for two reverses in a row it switches to Original with a notice. «Repair the camera automatically» switch, status and latest repairs in Settings › Car, item in the function check

New
- Seasonal themes, each in its own period and with its own switch: Christmas, New Year (fireworks and the new year), Valentine's Day, Carnival, Easter (calculated date), Halloween and the national day of the system country. Settings › Look and language › Holiday themes, with a 10 s «Try» and «Falling animation»
- What's new window with shorter texts and a professional tone

Fixes
- Settings › Look and language no longer closes the launcher
- CarPlay and Android Auto in the panel: no empty lilac or black band above the map. A new measure only counts if two readings in a row agree; switching CarPlay ↔ Android Auto or phone starts the measure again

#### 1.4.1
Safety
- Reverse: the safety net no longer gives up after 3 attempts. While the lever is in R and no camera is in front, the camera is brought back every half second, even if Android brings back the launcher (at start-up) or another app (CarPlay, Android Auto, MG home). A launcher that comes back in front in R leaves right away. The turn-signal camera closes as soon as R arrives and never opens in R
- Updates: the downloaded APK must match the sha256 written in latest.json, otherwise it is not installed

New
- CarPlay and Android Auto in the map panel take the shape of the picture: the map sits on top, whole, with no bands, cuts or stretching; below there is a strip with the music (cover or logo, title, previous / play / next) and the Map/Media switch. If the picture is narrower, the map uses the full height with side bands. Navigation apps keep the whole panel
- The useful area is measured better: from the system video and, if that does not add up, from the pixels (the empty band on top is gone). Until it is measured «Connecting…» is shown, never the empty band. MG4Link recognised and given the panel size
- The option is now called «Android Auto / CarPlay in the map panel»; the Fill / Whole / Stretch choice is gone (no longer needed)
- Holiday theme (Settings → Look and language): Automatic by default, from 8 December to 6 January. Lights on the panels, falling snow (stops when driving above 5 km/h, during calls and in reverse), snow on the car roof, a small tree, striped battery bar, golden border, «Happy holidays»
- Gestures: «Swipe down from the top centre» can open the climate (MG4 Clima or the original); the sides keep the quick panel. Works over full-screen CarPlay and Android Auto too

Fixes
- Quick panel: the Wi-Fi tile no longer disappears when the command fails (the Wi-Fi settings open). No tile disappears because of an error
- Quick panel that sometimes did not come down: taller start area on the home, short swipes accepted, gesture restored after a system panel
- SAIC side bar: with «Always hide the system dock» it stays in the original launcher; values written by other apps are kept
- Day/night theme: follows the headlights in about 5 s (before, over a minute), a single switch at dawn and dusk, starts with the theme of the last trip without flashing, and no longer reverses a change made by the car
- Diagnostics: permissions explained when the launcher is installed as a normal app, camera turned off by MG4 Camera Mod no longer marked as an error, log relay 502 errors no longer marked as errors
- Read-only study of the instrument cluster (screens, free area, page, car and AllGo services): log only, nothing drawn on the cluster
- Cleaner logs (denied tyre sensor permission written only once); build: CLAUDE.md says where to get MG4 Store; removed a test that did not apply to this variant

#### 1.4.0
Safety
- The launcher no longer covers the reversing camera. Before, at start-up it could open over MG4 Vista, the original camera or other 360 apps. Now it does not come to the front or open any app while the lever is in R, in the 3 s after, or with a camera in front (only commands tapped by the user work outside R). One single camera list for the whole launcher
- Safety net: if the original camera it opened stays under the launcher, the launcher steps back and reopens it (at most 3 times). With a 360 app installed it waits 1.5 s more, so two cameras never open on top of each other
- New check «Camera never covered by the launcher» in the diagnostics

New
- Map panel: CarPlay and Android Auto fill it with no bands («Fill» mode, default; the cut is on the right, the left column stays whole). In Media and navigation → «Fit in the panel» you can also choose «Whole» (everything visible, with bands) or «Stretch». Remote tuning with releases/riquadro.json
- The start-up (or phone) profile is applied while driving too, for the settings the original app allows while driving. The others (Custom, ACC/TJA) are applied by themselves at the first stop in P. Small notice at the top
- Home: «Tyre temperature» below the pressure, new option, off by default

Fixes
- CarPlay: the track bar no longer jumps back to zero (Spotify)
- Diagnostics: update read at the last successful try, dock hidden also with another app's value, home returns without counting the start-up resume (which no longer changes the station if the radio is already playing), DELETE_PACKAGES optional with an explanation, quick apps that cannot be opened flagged in the settings
- Reboots: one line for the boot reason and a summary of the programs closed in the last 10 minutes

#### 1.3.9
Fixes
- Map panel with CarPlay and Android Auto redone: the video (measured at every connection, without the empty band at the top) is scaled to fill the panel keeping its proportions and starts from the top left corner; everything is computed on the final size of the panel, and touches follow the same path. Before, Android Auto ended up bottom right under a black area
- Map panel: the full screen button is now at the bottom right (at the top it was covered by the Bluetooth and Wi-Fi row). With «Touch in the panel: controls the app» the touch goes to the app, with «opens full screen» it opens as before
- When the phone connects, a panel that has already started is no longer reopened full screen by mistake; if the panel does not start, the home retries and the log says why
- Map panel log lines written only when the size is steady: no more hundreds of identical lines
- Restarts: the report keeps the process and the full tombstone message, 200 kernel log lines and the boot reason where Android allows reading it
- Reverse gear: the backup camera opens after 1.5 s instead of 3

New
- «Show only the map in the panel (without the CarPlay bar)» in Media and navigation, off by default
- Wireless charging icon without a switch: it appears by itself next to Bluetooth and Wi-Fi (home and top panel) when the phone is charging or there is a warning
- «ADB debugging» in Settings → System, with the MG4 ADB app (USB and Wi-Fi, Wi-Fi only with the car parked)
- Default navigator → «Other app…»: CarPlay / Android Auto apps too (like MG4CPlay) and «Show all apps»
- Icons with the same stroke everywhere; X and gear as the model for all MG4 apps (docs/modello-x-ingranaggio.md)

#### 1.3.8
Fixes
- Android Auto in the map panel: the launcher reads where the app really draws the video and shows exactly that part, with bands where needed (before: black band at the top and map running off the bottom and right); touches follow the same correction
- Reverse gear: if no camera is in front after 3 s, the launcher opens the original camera; it does not re-enable receivers turned off by other apps, but the log says which app answers the R
- Gestures and panels never in reverse, during calls or over MG4 Vista and the other 360 apps
- Unexpected restarts: in the «Cause according to Android» section the entries of an earlier boot are marked as such, and DropBox is read again 2 minutes after boot (scatola.causaRiletta line)

New
- Gestures on for everyone (bottom edge also over Android Auto and CarPlay, top panel, quick menu): only once, then your choice in Settings → Gestures stays
- Phone wireless charging icon on the home screen (off by default, only on cars with the pad): phone charging or a warning with the reason
- «Close the climate panel when it drops by itself» (experimental, off by default): it closes only after it has appeared and never if you opened it
- Read-only SystemUI study for 14 days: bootloader state, climate panel and top panel read with a targeted dumpsys, climate power-on from the service event

#### 1.3.7
Fixes
- CarPlay and Android Auto in the map panel are shown whole, nothing cut off; «Open full screen» moves the projection to the main screen instead of leaving it black
- Station list: a tap plays exactly the station you touched, even with stations that keep changing their RDS name; the list is no longer rebuilt under your finger
- Opened apps (quick apps too) stay in front: launcher windows over apps are no longer mistaken for the launcher, so the floating Back button and gestures don't disappear
- Unexpected restarts: correct classification (a parked car no longer shows as «driving»), the last car line is written at shutdown too, and the report includes a «Cause according to Android» section (DropBox, last_kmsg, pstore, technical text only)
- More stable turn-signal camera: new surface on each activation, no pause after an error, upright image, lever read by events (contribution by lukeet332, PR #61)

New
- 360 button: choose the app among Automatic, original 360, MG4-360-Camera-App, MG4 Vista and MG4 Camera Mod (only the installed ones); if the app doesn't open within 3 s the original one opens
- «When the phone connects» option: CarPlay / Android Auto full screen (default) or in the map panel
- Read-only studies, for 14 days: windows, climate screen at start-up, SystemUI (no commands to the car)

#### 1.3.6
Fixes
- The Home key never changes the station

#### 1.3.5
Fixes
- The Home key no longer changes the radio station
- New icon
- Lights and tyres on the car picture (turn it on in Settings)

#### 1.3.4
Fixes
- The system dock no longer shows when you open the top panel
- Restarts reported only when they really happen
- Turn signal camera also with MG4 Vista
- Fewer calls to the radio, more stability
- Android Auto and CarPlay in the map tile without distortion or cropping

#### 1.3.3
- Logos, favourites and DAB list in a folder shared with MG4 Radio
- The Radio button opens MG4 Radio when it is active
- More versions of the radio service recognised

#### 1.3.2
Fixes
- The top panel no longer opens the system side menu
- Updates and packs: right away on Wi-Fi, on the car's data it asks first

#### 1.3.1
Fixes
- More reliable weather: asks for the approximate location when needed
- Black box without false alarms when the car is stopped
- Old firmware: the radio is repaired every time it is needed, only when stopped

#### 1.3.0
Fixes
- **Black box**: no more false "unexpected restarts". A normal shutdown stays normal even if Android writes a few more
  lines afterwards; the automatic report is sent only with real evidence (a system crash, or the car on in the last
  line). Radio calls are written only when something changes, plus a summary every minute; no more empty characters in
  the files and logs.
- Function check: no ✗ for other people's errors (crashes of the previous version, 360 app without preview, no
  internet, uninstalled quick apps, old radio not started yet, steering wheel keys not pressed).

New
- **New top panel**: time, date, weather, status icons, large brightness bar and 8 tiles (Wi-Fi, Bluetooth, mobile data,
  hotspot, night theme, edge gesture, navigation voice, screen off). Tap = on/off, long press = settings. Choose which
  ones and their order in Gestures; it follows your finger when you open it.
- **Weather** next to the outside temperature, with one word ("partly cloudy", "risk of ice"…). From the built-in
  weather app or from Open-Meteo with an approximate position that is never saved; frost and heat also without
  internet. It can be switched off in Home.
- **8-key climate menu**: AUTO, A/C, recirculation, air direction, demist, rear window, quick defrost and a key to open
  the climate app.
- **Buttons under the car and Drive group items**: choose which ones to show and their order (by dragging). With all
  buttons hidden the car takes the space.
- On cars with the old radio, if MG4 Diagnostica is still installed, a one-time notice to uninstall it.

#### 1.2.3
Fixes
- The launcher no longer crashes at start-up before unlock (it happened three times at every boot since 1.2.0).
- **Black box**: the launcher keeps the latest events in a small memory (at most 128 kB). After an unexpected restart of
  the infotainment it sends by itself what happened before (only with "Send logs automatically" on). The diagnostics
  have a new "Previous start" section.
- Crashes from before a restart stay in the log (the crash buffer is read by time, no longer by number of lines).
- The **Default navigator** setting is back in proportion (buttons under the text). The same for "The 360 button
  opens", "Panel next to the climate" and "Service mode".
- Diagnostics without false permission errors: those of apps that are not installed, or optional ones, do not count.
- On cars with old firmware (R40–R59):
  - repair of the broken DAB radio reminder is more decisive, but only when parked in P;
  - for 60 s after READY or a gear change the launcher does not query the radio by itself and postpones automatic
    commands. This is a safety measure, not the cause of the restart in D (issue #4): that is still to be found with
    the black box.

#### 1.2.2
- **Intelligent battery heating while driving too**, as in the original app (issue #37, thanks to **confor1max**). State
  re-read before the command and after 2 s; if the car does not accept it, the message says so. When on, the button is
  all **red** (charging bar, Driving group, quick menu) and the Driving button shows a red dot. New key in the **quick
  menu**.
- **Indicator camera in the car card** (PR #56 by **lukeet332**, thank you!): with the turn signal on, the car card fades
  into the 360 app side camera and then back. Off by default (Settings → Home); the setting appears only if the 360 app
  with the preview is installed (MG4 360 by **jamakr4**, for interoperability only: no code
  copied). The original camera is never touched. New line in the Function check.
- **Bottom-edge gesture**: if you had turned it off by hand it stays off (1.2.1 turned it back on for everyone); it is
  still on by default for those who never chose, as on the other versions.

#### 1.2.1
- Bottom-edge gesture on for those who update too (turn it off in Settings → Gestures); with MG4 Swipe active it stays
  off by itself.
- What's new popup with the right notes for the version.
- Cluster module: the setting is hidden on cars without the cluster app (as on the other variants).
- Function check: new line "Steering wheel ★ keys (excluded)".

#### 1.2.0
Fixes
- **Radio with the car off**: if the infotainment wakes up by itself with the car off (for example while charging),
  nothing starts any more. The saved source resumes only when the car is really on, **once per trip**, never over
  CarPlay or Android Auto; the Home button never touches the source. New option "Resume audio at start-up".
- The **CarPlay/Android Auto** chip among the sources switches only the audio, without opening the screen.
- **Apps in the map panel** (ABRP, Waze…): taps control the app, a button opens it full screen, the app stays alive and
  if it jumps to full screen the panel closes.
- Reverse: the camera has 6 s to open; DriveHub Kamera counts as a 360 app.
- Function check: the "Log" line looks at the last real upload.

New
- **Driving section** and Driving group: drive mode and regeneration (while driving too), Custom settings, brake pedal
  response (formerly "Brake pedal").
- **Driving profiles** (up to 5): at start-up, with the phone or by hand; export/import to a file.
- **Quick apps** next to Map/Media: from 0 to 3.
- **Battery heating** in the Driving group too (optional, in the warm colour when on).
- **Bottom-edge swipe** like MG4 Swipe, over any app, even without the accessibility service; on by default on new
  installs.
- **Instrument cluster module**: consumption, power or tyres instead of the Navigation or Media page.
- Ideas taken from [MG4 Control](https://github.com/SliDeeN/MG4Control) by **SliDeeN** and from [MG4 Swipe](https://github.com/Tommasov/MG4_Swipe) by **Tommasov**.

#### 1.1.0
- **Intelligent battery heating**: the launcher used to show it the wrong way round (it looked on when it was off). Now
  the state is right and the switch works. The launcher never turns it on by itself.
- **Automatic theme decided by the sun**: in daytime it stays light even with the headlights on; with the sun low,
  headlights on bring night forward; after sunset it is dark.
- **Android Auto in the map panel** (Media and navigation): Off, from the launcher, or with **MG4Link** (thanks to
  **lukeet332**). A tap opens it full screen; never during a call or in reverse.
- **Pull-down panel**: Wi-Fi, Bluetooth, hotspot and mobile data, if the car lets them be controlled.
- **360 camera**: if another 360 app is installed (MG4 360, MG4 Camera Mod) the launcher no longer touches the original camera.
- **Function check**: inside temperature and headlights that the car does not provide, and having no internet, no longer count as errors.
- **"Battery heating" button** among the home charging buttons: it now turns heating on and off (only when stopped).
- Time bar that moves with **Spotify** too; **MG4Link** in the app list when it is installed.
- Log upload more patient on slow connections; radio at power-on waits until the tuner is really ready.

#### 1.0.9
- The original 360 camera is always restored if another app had disabled it.

#### 1.0.8
- **Settings reorganised into 8 sections**: Car, Home, Bottom bar, Charging, Media and navigation, Gestures, Look and
  language, System. Tests, simulations, diagnostics and logs are in **System → Tests and diagnostics**.
- **Edge gestures**: from the bottom edge, on the left you go back, on the right you return to the launcher (or the
  chosen app); **floating Back** button; **quick menu** from the left edge (launcher as home, theme, LKA, One Pedal,
  Power off). All optional.
- Launcher **panel from the top**, with the screen brightness.
- **LKA and One Pedal** can be changed while driving too, as in the original app.
- **Intelligent battery heating** in Settings → Charging (only when stopped).
- **No more "Always / Just once" question** after installing or updating an app.
- The **system theme** no longer goes back to night by itself.
- **Radio at start-up**: with Android Auto or CarPlay as the last source it waits for the phone, without starting the
  radio underneath.
- **Charging animation**: the green flow only when power is really flowing; with scheduled charging the start time is
  shown.
- **Media panel**: no repeated source, bigger artist and album, progress bar that moves with Android Auto, new
  **Playing app** source (Spotify, YouTube Music…).
- **Coloured temperature arrows** (optional, on by default).
- **Unreadable radio names** fixed.
- The **log queue** no longer gets stuck.
- Lights test in the Function check: with the lights off it shows "not tested", not an error.
- Thanks to those who reported: **Bootino**, **confor1max**, **Nickous** and **HeliosXenon**.

#### 1.0.7
- **Safer log upload** (through a relay server).
- **Full diagnostics**: a button in Settings → System collects and sends everything needed to fix problems. It also
  runs by itself once per version (optional, read-only).
- More accurate **function check** after start-up: it waits for network and services instead of reporting errors.
- **System bars** fixed during calls (thanks to **lukeet332**).
- **Cover art with CarPlay**, when the phone sends it.
- **Instant consumption** next to the battery (optional).
- **Charging animation** without the frame around the car.
- More reliable **Android Auto and radio** at start-up.

#### 1.0.6
- **Turn off the car** now works (only in P, checked again before the command).
- **Charging animation**: **Simulate charging** button, much faster preparation and a log sent automatically on the
  first charge.
- **Android Auto and CarPlay among the sources** while the phone is connected, with title and artist.
- **Bigger song and station text**.
- **Swipe up to go back** (optional).
- **Navigation in a window** with the chosen navigation app.
- **Air direction, front demist and rear-window heating** in the Climate menu (thanks to **sommistica**).
- No more false station error in the **Function check**.
- More reliable **radio** at start-up.
- **Android Auto, USB stick and radio** work normally again at start-up (the dongle restart only acts with a real
  dongle).
- **Dark theme when the headlights are on** (optional).
- **Swipe down from the top in full screen** (optional).
- **Choose the 5 buttons** of the charging bar.

#### 1.0.5
- **Charging animation**: it now really starts when the cable is plugged in with the screen on (it used to mistake
  ignition ON for READY).
- **Settings** keep their scroll position even after a pause.
- The **animation pack** is downloaded again automatically when it is updated.
- **Turn off the car** from the settings (only in P).
- The **car panel** can be hidden.
- Navigation **manoeuvre icons** (thanks to **sommistica**).
- **Navigation in a window** inside the map panel (experimental).

#### 1.0.4
- **Safe uninstall** (issue #29): "Uninstall" turns the original MG home back on, checks that it is really active and
  only then removes the launcher; while the confirmation is on screen the launcher no longer switches it off again.
  Opening the Android settings also turns the MG home back on in advance. If you are already stuck on "Smartphone
  starting", the small **MG4 Ripristino Home** app (`releases/MG4HomeRescue-1.0.apk`) turns the original home back on.
- **System-wide day/night theme**: the launcher now decides it (manual choice, headlights, sunrise/sunset) and writes
  it to the system, so Climate, MG4 Control, MG apps and the pull-down panel follow by themselves. Before, without the
  original launcher, the system often stayed on "night".
- **Headlights read from the car** (side lights and dipped beam): headlights on the drawn car and a more accurate theme.
- **New home**: Map/Media at the bottom, before the favourites; FM/DAB back under Radio; bigger source buttons, each
  with its own background. CarPlay and Android Auto only in the bottom bar, with their original icon.
- **Station list** easier to read, higher up (next to FM/DAB) and to the right; whole rows only.
- **Car drawn from the 3D model**: the same car as the charging animation, in the same pose and colours, so the switch
  to the animation is seamless. Colours, wheels, black roof and lit headlights are still there.
- **Settings** (issue #33): changing an option keeps the page where it was, instead of jumping back to the top.
- **Uninstalling apps** (issue #26): long-press the icon of an app you installed → "Uninstall", with confirmation.
  System apps, MG apps and our own apps are protected.
- **"Extra large" size** fixed: every source keeps its label, radio buttons no longer cut, bottom bar text no longer
  truncated; text, buttons, favourites and list grow with the chosen size.
- **Charging animation**: when you plug in the cable the car comes to life (plug-in, charging, charge complete,
  unplug). The pack for the chosen colour downloads by itself; it can be switched off in the settings.
- **MG4 Store included**: on the first start it installs itself if missing, then it updates on its own.
- **Choose your audio sources** and **your navigation app** (Google Maps, Waze, ABRP...).
- **Radio at start-up** more reliable: it waits until the tuner is ready (up to about a minute).
- **Return after reversing**: brings the window that was already open back to the front, without restarting apps (no
  more permission requests from other apps).
- Feature check with the "system theme", "headlights" and "charging animation" tests; Radio Fix patch log.
- The 1.0.3 "Order at the top" option is no longer needed and has been removed.

#### 1.0.3
- **Day/night theme**: on cars where the system is always stuck on "night" the launcher now notices (uiMode that hasn't
  changed for 12 hours of power-on and contradicts the sun) and follows the headlights and sunrise/sunset. No more
  night theme in broad daylight. The manual Day/Night choice still takes priority.
- **FM/DAB** back next to the radio controls, as up to 1.0.1, and bigger.
- **Order of the controls at the top** of the right panel, new option in Settings → Home: "Sources, then Map/Media" (as
  before) or "Map/Media, then Sources", handy if you use the screen with your right hand.
- **Panel next to the climate** can be configured (Bar and buttons): Media as before, up to 6 phone favourites to call
  with one tap, or up to 6 app shortcuts.
- **Radio**: the station list updates by itself after a search and when you come back from the Radio app; if it's
  empty, favourites are shown.
- **Bluetooth at start-up**: music restarts only once the phone is really connected (up to 30 s wait); title and artist
  come from the phone first, then from the system.
- **Inside temperature**: Automatic / Show / Hide; if the car doesn't provide it the option disappears by itself.
- **Feature check** in Settings → System: checks, read-only, what works on this car (services, temperatures, theme,
  USB, Bluetooth, stations, steering wheel buttons, updates, logs) and lets you send the log.
- Fixed a crash when opening an app without an activity name; if the app chosen for a button is gone, the default
  button comes back.

#### 1.0.2
- **Day/night theme** more reliable and the same on every version: it follows the system when it's reliable,
  otherwise the headlights, otherwise sunrise and sunset worked out offline. It waits one minute before switching, so
  it doesn't flash in tunnels. The manual Day/Night choice stays and takes priority.
- **After reversing** you go back to the previous app by yourself (CarPlay, Android Auto also through a box or dongle,
  navigator). It can be turned off in the settings (Startup and apps).
- **Radio**: if the radio service isn't ready at start-up the launcher retries by itself, with no errors. Switching
  from Bluetooth to radio now really plays the radio, also with the Play button.
- **Source at start-up**: the last source actually used comes back (Bluetooth, radio, USB, CarPlay/AA); if it isn't
  available, the radio. Switching to Bluetooth is more reliable and the media card shows controls, title, artist and
  cover art when the phone sends them.
- **Inside temperature** is back as an option: if the car doesn't provide it you see "--", never the outside
  temperature.
- **Look**: the FM/DAB choice sits under the Radio button, linked by a line; bigger tyre pressure without labels;
  the 360 camera button and icon now read "360°" (USB video has its own icon); headlights lit on the drawn car when the
  car's lights are on; compact outside temperature on the left; smoother animation to the Apps screen.
- **Top-right button** of the panel can be set: CarPlay/Android Auto (as before), an app of your choice, or none.
- **Charge limit** shown automatically only if the car supports the command, with an Automatic / Show / Hide choice;
  **scheduled charging** among the charging buttons, on cars that support it.
- **Remote updates and notices**: automatic check at start-up and every 6 hours, Update button also from the home
  screen, important notices and forced update only with the car stopped.

#### 1.0.1
- The settings menu scrolls again and the updates section is always reachable

#### 1.0.0
- **Touchscreen Home button**: now always returns to the launcher, even from car Settings or another app, without
  re-enabling the MG home.
- **Unlock charging socket**: new always-visible button on the charging bar, with confirmation before sending it;
  it explains itself if the socket status isn't known yet.
- **Climate icons**: the bottom bar and the Climate/Comfort panels now use the official MG4 Clima icons (A/C, AUTO,
  recirculation, heated seats and steering wheel), with color and highlighted background by state (on, warm, off,
  unavailable), day and night. Added a **Front defrost** tile to the Climate group.
- **Reorganized settings** (Bar and buttons, Radio and logos, Startup and apps sections), configurable
  **distance unit**, a **360 button** you can choose what it opens, a **personal logos folder** from USB, and a
  **default navigator** for the map panel.

#### 0.9.8
- **CarPlay/AA dongle restart**: phones connected with a cable (iPhone, Android Auto) are no longer reset. It only acts
  on wireless dongles recognized by name (e.g. smartlinkBox, OKBox, AAWireless, SmartBox, AutoKit) or already seen in a
  session with the dongle's name; CarPlay dongles that show up as an iPhone are recognized after the first session.
  With a phone connected the USB port is left alone. The log shows why each device was excluded.
- **Speed**: the launcher grants itself the speed permission; if the car doesn't allow it, speed is no longer read
  and this is written to the log only once.
- **Certificates**: added the USERTrust ECC and Sectigo R46/E46 roots (besides USERTrust RSA) for logos, updates and
  log upload; the log shows the exact cause of connection errors.
- **Android first-time setup**: if the home turns out to be Android's first-time setup, the launcher recognizes it,
  writes the setup state to the log and doesn't treat it as the MG home.
- **Logs**: nothing is sent from phones, emulators or unrecognized firmware.

#### 0.9.7
- **App screen**: separate size for icons and text (larger), chosen in settings.
- **Dongle**: the log records whether the dongle reappears after the reset.
- **Certificates**: added the USERTrust RSA (Sectigo) security root for connections to GitHub.

#### 0.9.6
- **Reliable start**: the launcher becomes the system home and always starts when the car turns on and with the Home
  button. Only the main screen of the MG home is turned off (the rest of the MG app keeps working); it comes back by
  itself with workshop mode, the switch turned off, "Uninstall", opening the MG home on purpose, or if the launcher
  closes 3 times in 3 minutes. It can be turned off in Settings › System.
- **More reliable start**: opening the MG home on purpose no longer blocks the next start; if the MG home doesn't
  show up the launcher opens anyway; if another app removes its accessibility service it puts it back; warning if
  another launcher is installed.
- **Radio logos**: Australia and South America (downloadable packs), and the country can be typed by hand (Code button).
- **Heated seats in the Comfort panel**: 3 → 2 → 1 → off like the single buttons (before, "off" didn't stay);
  with right-hand drive the driver is on the right and each tile controls the seat in front of it.
- **System climate panel**: with MG4 Clima open it closes by itself as soon as it appears.
- **CarPlay / Android Auto**: opens with a single tap and has its own icon in the bar while the phone is connected.
- **Settings**: removed the blank space between Car panel and Bottom bar.

#### Work in progress
- On-car check of MG navigator guidance.

<details>
<summary><b>Older versions</b></summary>

#### 0.9.5
- **Driving group** in the bar (car icon between the lane lines): LKA, One Pedal, **driving assistant** (Off / ACC / TJA)
  and **brake pedal feel** (Comfort / Medium / Sport) in a single panel, only the controls the car has. Assistant and
  pedal can only be changed with the car stopped.
- **3-state recirculation** like the original climate app: Inside → Outside → Auto, with a changing icon.
- **Inside temperature removed**: the car does not send it to the screen (the "ambient" value was the outside
  temperature). The settings explain why.
- **Apps page**: with **Modifica** (Edit) you can now hide the car apps too, not only the installed ones.

#### 0.9.4
- **Fan set to OFF**: the car doesn't accept the fan at 0 and put it back to 1 after a moment. Like the original app,
  the fan goes from 1 up and OFF now really turns the climate off.

#### 0.9.3
- **Choose your wheels** in the settings (Car, under the colour): 16″ black covers, 17″ Aero two-tone (standard),
  18″ Luxury / Trophy and 18″ XPOWER. They show on the car in the home and in the preview.
- **More reliable outside temperature**: the launcher checks the firmware validity flag, like the original panel, and
  no longer shows invalid values such as -40°.
- **Inside temperature hidden**: the car doesn't provide it through the standard properties. The one called "ambient"
  is the outside temperature, which used to show as inside with the option on. The launcher now looks for it among all
  the car properties and writes what it finds in the logs, so it can be added in a future version.
- **CarPlay / Android Auto dongles**: those that show up as an iPhone or an Android phone (e.g. SmartBox) are now
  recognised too. If no session starts after the delay, the device is restarted. The media port is also learned when the dongle
  is already plugged in at start-up.

#### 0.9.2
- **Radio on firmware with the `RadioService.3A111` service**: if broken DAB reminders were left in the radio service
  (created by versions before 0.9.1), the radio crashed at every start and the infotainment rebooted every 10–15
  minutes. The automatic repair waited for the radio service to be stopped, but in a continuous crash it never is:
  now, with continuous crashes, it repairs straight away (one reboot at most, then the loop stops). The repair clears
  the radio service data, so the saved stations too.
- **What's new popup for every version**, fixes included.

#### 0.9.1
- **Radio on firmware with the `RadioService.3A111` service**: in this radio service version the commands are shifted
  by one compared to the others; the launcher now uses the right table for each version. No more empty DAB reminders
  that crashed the radio and rebooted the infotainment. With a radio service we don't know yet, station list, play and
  DAB logos go through the original Radio app.
- **Online music** only appears if the car has Amazon Music or Spotify.
- **Wireless CarPlay / Android Auto dongle**:
  - also recognised by its name (OKBox, SmartBox, smartlinkBox…) and learned during every session, even late ones;
  - **media port**: when you plug the dongle (or a USB stick) in with the car on, the launcher sees which USB port came on
    and remembers it. If CarPlay/AA doesn't start at start-up, it switches **only that port** off and on again, like
    unplugging and replugging the dongle; the *Restart CarPlay/AA* button does the same. With a USB stick plugged in it
    does nothing; the modem and other internal devices are never touched.
- **Climate button**: if [MG4 Clima](https://github.com/ernestomicco2026-cell/HVAC-Clima-MG4) is installed it opens it
  directly, without briefly showing the original climate app. Without MG4 Clima everything stays as before.
- Radio software collection: versions already analysed are no longer requested.

#### 0.9
- **The home opens by itself at start-up**: on some cars (e.g. R69) the firmware brings the MG home to the front *after*
  the launcher, and the launcher used to miss it. Now, until the MG home has appeared, the launcher waits for it (up to
  3 minutes) and then comes back to the front; *Press Home automatically* also retries instead of trying once.
  Rear camera, CarPlay/Android Auto, calls and an MG home opened on purpose are left alone as before.
- **No more crashes at start-up**: before the system is unlocked the launcher settings can't be read; the launcher now
  waits for the unlock instead of closing 2-3 times at every start.
- **Radio on older firmware** (`RadioService.*` radio service, e.g. R46): the launcher only controls the radio 30 s
  after the radio service starts, otherwise it opens the Radio app (home: *Radio starting*). If the radio service
  crashes because of a **broken DAB reminder** (an MG firmware bug that can make the infotainment reboot over and over),
  the launcher repairs it by clearing the radio service data while it is stopped (at most 3 times a day; home:
  *Radio repairing*). Recent firmware (R69, R73) works as before.
- **Amazon Music**: the *Online music* source recognises Amazon Music (European cars) as well as Spotify. If nothing
  plays after choosing it, for example on first use without a login, the Amazon Music app opens. Amazon Music is also in Apps.
- **Large battery percentage** (Settings → Home): swaps km and percentage.
- **Bigger, brighter inside/outside temperature and battery percentage.**
- **Uninstall from the car**: Settings → System → *Uninstall MG4 Launcher*. It restores the original MG home and removes
  the launcher, no computer needed.
- Diagnostics: radio service version and profile, repairs, music apps and media sessions; on cars with a radio service
  we don't know yet, the launcher sends a copy of that software to the private log repository so it can be analysed.

#### 0.8.3
- **Station names always shown**: the station list and the favourites always show logo, name and frequency (or DAB+),
  even when there is a logo. Only the large cover keeps the logo on its own, with the name next to it.
- **Fixed automatic logo country**: the MG firmware uses language regions that are not the car's country (Italian cars
  showed up as Switzerland, French ones as Belgium) and downloaded the wrong pack. The country now comes from the car's
  **time zone**, then from the launcher language and only last from the region; DAB stations (RDS country code)
  confirm the choice or correct it when the time zone is not enough. Countries chosen by hand are kept; cars on
  *Automatic* get the right pack at the first start and the wrong one is removed. Diagnostics list every source and
  the chosen country.
- **More logos found**: DAB names starting with `#` (`#RTL 102.5`, `#RadioZeta`) and the RTL 102.5 variants
  (b&s, Best, Disco, Napulè, Traffic, Caliente) use the station's logo; KISSKISS, RMC, Radio Italia SMI, RadioItaliaLive and
  105HITS are recognised too. Italy pack updated.

#### 0.8.2
- **Grouped buttons** in the bar: **Climate** (A/C, AUTO, recirculation) and **Comfort** (heated seats and steering wheel).
  One tap opens a panel with big tiles above the bar (it closes when you tap outside or by itself after a few seconds);
  seats go off → 1 → 2 → 3 → off. Long press: A/C or driver's seat. They also work with the large bar, which now has the
  mini player again. They can be turned off in settings (*Grouped buttons*).
- **LKA** (lane keeping) and **OPD** (One Pedal Drive) in the bar, with the car's real state: manual command only, nothing
  automatic at start-up. They only appear if the car has them; they can be hidden.
- **Radio logo packs per country**: downloaded once (with an integrity check) and then they work offline; automatic
  country or one or more countries of your choice, *Update* and *Delete* in settings, install from a USB stick. More RDS
  names recognised. With a logo the station name is not shown.
- **Restart of a CarPlay/Android Auto dongle** that does not connect: only with a recognised wireless dongle (never with a
  wired phone or a USB stick), at most 2 attempts per start, never during a call. Adjustable wait and a *Restart
  CarPlay/AA* button in settings.
- Lighter launcher: logs without repetitive system lines, unused texts and icons removed, lighter car images (identical),
  logos no longer inside the app.

#### 0.8.1
- **CarPlay / Android Auto**: previous, play/pause and next work again (also with wireless adapters): commands go
  through the car's CarPlay service, as in the original MG launcher.
- **Radio on older SWI68 firmware** (R46, R59): the launcher no longer restarts the car's radio service by itself,
  which kept crashing there; if it still crashes right after connecting, the launcher stops using it and leaves the
  Radio app working (a notice appears in the Media panel).
- More detailed diagnostics: CarPlay keys, bar commands (climate, seats, fog lights, recirculation) and car service
  crashes in the log.

#### 0.8.0
**New**
- **Charging buttons** (option, replacing the tiles under the car): charge limit, AC current (6 A, 8 A, 16 A, Max) and
  start/stop, which detects by itself whether the car is plugged in to charge or for V2L. They use the same commands as
  the original Charge management page, only with values the car accepts, and ask for confirmation before starting or
  stopping. When off, the car gets the space.
- **Recirculation** in the climate bar (hidden if the car does not support it).
- **Large bar** option: bigger climate buttons, the mini player makes room (music stays in the Media panel).
- **Date** next to the time (option, off by default), in the chosen language.
- Status shows only while charging or using V2L (type, power, time left); "Ready" and average consumption removed.
- Tyre **pressure unit**: Automatic, bar, kPa or psi.
- **Radio logos**: built-in pack, downloaded logos kept for good and reused offline, **MG4Launcher/loghi** folder for
  your own (takes priority); the logo replaces the name on the cover.
- **360°** button shows the text instead of the icon; option to hide the **rear fog** button.
- **Press Home automatically after power-on** (off, 5, 10, 15, 20 or 30 seconds): once only, and only over the MG home.
- **What's new** popup on the first start after an update.
- **Polish** language.

**Fixes**
- **CarPlay / Android Auto**: when the phone is playing it becomes the active source, so next and play/pause control the phone.
- Installed on an **SWI69** car (or on a device that is not an MG4) it shows a notice with a link to the right version and does not try to connect.
- If an original app is missing on a different firmware its main screen opens; if it is missing altogether the button is disabled.
- Interior temperature: if the car does not provide it, it is not read again and the option is hidden.
- No more queries to a configuration provider that does not exist on SWI68.
- Radio logos without network: retries pause instead of thousands of errors.
- Media right after power-on: commands wait for the service to be ready.
- The home has its final size from the first frame: the car no longer shrinks when tyre pressure arrives.
- Log upload: a file that is already there no longer stays in the queue.
- The Map and CarPlay tabs clearly say they are shortcuts.

#### 0.7.4
- **Faster start at power-on**: a launcher accessibility service (turned on automatically; it only looks at which app
  comes to the foreground and does not read screen content) starts with the system, before the boot-completed
  signal that arrived after about 30 seconds: as soon as the MG home appears, the launcher comes back to the front.
  It also works when the screen wakes up. The 400 ms check stays as a fallback if the service is not active.
- **Use as default home** (Settings → System): when off, the original MG home becomes the default again, also at
  power-on, and the launcher works as a normal app (updates and log upload keep working). Before turning it off the
  launcher explains how to come back.
- **Service mode** (Settings → System): for 1, 3 or 7 days the car uses the original MG home, without updates or
  notices; when it expires (checked at power-on and periodically) the launcher comes back by itself. It can be
  cancelled earlier by turning the switch back on or, if you open the launcher during service mode, by answering the prompt.
- In the diagnostics: start-up times (process, accessibility, boot, MG home, launcher), accessibility service status,
  default home and service mode.
- The **Android settings** and **Android files** icons on the Apps page, added in 0.7.3, are still there.

#### 0.7.3
- On the Apps page, at the end of the car apps, two new icons: **Android settings** (Android's system settings) and
  **Android files** (the car's file manager: DocumentsUI, the MediaTek one or File Explorer, otherwise Android's
  document picker). Each icon appears only if it really exists on the car.
- The other Android system apps stay hidden as before.
- In the diagnostics, the `app.sistema` line says whether the settings and the file manager were found.

#### 0.7.2
- **The launcher starts at power-on**: at boot the firmware opens the MG home by name, skipping the default home.
  Now, as soon as the car switches on, the launcher checks the app in the foreground every 400 ms and, when the MG
  home appears, reopens itself (at most 3 times, so it never fights the firmware). The check stops once the launcher
  has stayed in the foreground for 5 seconds, or after about a minute at the latest.
- It does nothing if another app is in the foreground (reversing camera, CarPlay, Android Auto, a call, system
  notices) or if you deliberately opened the MG home with *Open the original MG home*.
- At every start the launcher **re-confirms that it is the default home**, which a firmware or system app update
  can reset.
- New diagnostics entries (also in the uploaded logs): boot time, how many seconds until the MG home appears,
  whether the launcher was reopened and how many attempts, default home status.
- **Heated seats**: the button follows the same cycle as the car and the original launcher — first tap maximum
  level (3 marks), then 2, 1 and off. Before, the marks briefly showed the opposite order (1 → 2 → 3) and lost
  track with quick taps: now every tap moves one level on from the last one shown, and each tap reaches the car
  in the right order.
- **Heated steering wheel**: the button always switches between on and off, whatever value the car uses for "on".
- In the diagnostics, for each seat, the level expected after the tap and the one read from the car.
- Fix for the automatic upload of diagnostic logs.

#### 0.7.1
- **New settings**, with the same design as the SWI69 version: full screen, split into five sections (Car, Home,
  Appearance, Driving, System) with a menu on the left (the open section has a side bar and a filled icon); each
  section has its own title and close button, large rows grouped in cards, switches and choices that follow the
  control size, the same by day and night, with the menu on the right for right-hand drive. The version and update
  status sit at the bottom of the menu, with **Install** when a new one is out. Service diagnostics open from System.
- A **car preview** with the chosen colour in the Car section; all languages shown together in Appearance.
  The default navigator is chosen by long-pressing a button of the *Open with* row on the Map.
- **Interior temperature** is now optional (Settings → Home), off by default because many cars don't provide it:
  when off it isn't even read; when on it shows the value, or "—°" if the car doesn't provide it (never 0°).
- **Automatic upload of diagnostic logs**, anonymous: 90 seconds after start, every 30 minutes and with *Save log*;
  without a connection they are queued. It can be turned off in Settings → System, which also shows the last upload time.
- The update pop-up opens the System section directly.

#### 0.7.0
- **Control size** in Settings: Normal, Large or Extra large. Only the buttons you touch get bigger (climate, A/C,
  AUTO, seats, fog lights, shortcuts, sources, FM/DAB, stations, tabs); texts and panels stay the same. With
  *Extra large* the mini-player makes room for the buttons (music controls stay in the Media panel).
- **Driving side**: same as car, left-hand drive or right-hand drive. With right-hand drive the home is mirrored:
  car and climate on the driver's side, temperature at the right end of the bar.
- **Room for the system light indicator**: on cars where the system bar always shows the indicator at the top left,
  the launcher keeps that corner free.

#### 0.6.3
- **Tyre pressure (TPMS)** now shown: the launcher requests the permission the radio needs to read the sensors.
- **Discreet notice for new updates**: when a new version is on GitHub, a small card appears at the top with
  **Update** and **Later**; it can be turned off in Settings → Updates.

#### 0.6.2
- Battery percentage **with decimals** (e.g. 76.6%), enabled in Settings → Display.
- Left and right **heated seats** (3 levels, with level marks) and **heated steering wheel**, after A/C and AUTO.
- **Tyre pressure (TPMS)** under the car, front and rear (amber below 2.0 bar); can be hidden.
- **Interior temperature** under the outside one.

#### 0.6.1
- Correct software name: **SWI68** (not SW168). Repository renamed to **Mg4-Launcher-SWI68**; the launcher switches
  to the new name for updates by itself (also from Mg4-Launcher-SW168 and mg4-launcher).

#### 0.6.0
- **Clock** in the battery panel, as large as the range; the percentage moves next to the bar.
- **Fog lights** in the bottom bar: rear always, front if the car has them (same commands as the original status bar);
  green / amber icon when on.
- **Bigger, easier climate controls while driving**: large temperature and fan buttons, new **A/C** and
  **AUTO** buttons with on/off state; more compact mini player.
- **Top-right indicators**: Bluetooth (on / connected), Wi-Fi (with strength) and T-Box mobile network
  (2G / 3G / 4G with bars), read like the original status bar.
- Media: with a phone connected, unselected sources show only their icon to make room for the indicators.

#### 0.5.0
- **Multilingual**: Italian, English, Spanish, German, Portuguese, French and Turkish. New **Language** setting:
  *Automatic* follows the car's system language (and updates by itself), or pick a language.
- **Map**: redesigned *Where to?* panel with a *Search for a destination* bar, the default navigator shown under the
  title, **Home** / **Work** tiles and a clearer **Open with** row.
- **Radio**: re-proportioned screen (artwork and controls) and a **list of the stations found** on the current band,
  with logos; the station on air is highlighted and kept in view.
- Repository renamed to **Mg4-Launcher-SW168** (now **Mg4-Launcher-SWI68**): the launcher switches to the new name for updates by itself.
  Sturdier update download (follows the repository move, retries from raw.githubusercontent.com).
- If you have 0.4.x: install this version with `adb install -r -f` (0.4.x still looks for the old name).

#### 0.4.1
- "Ricarica fino a" (charge limit) fixed: the car returns a code (5 = 80%), now converted to a percentage; the
  limit mark on the battery bar is in the right place too.
- Consumption: now the **average of the last 50 km**, like the car's Energy page, instead of the last-km value.
  Diagnostics also lists the car's other consumption values for comparison.
- Cleaner log: current and voltage no longer flood the events; no more attempt to write to Download.
- **V2L** is tappable: opens the Discharge (external socket) tab of energy management.
- GitHub releases: the APK is attached automatically (GitHub Actions) when the release is published.

#### 0.4.0
- Updates from the settings: the APK is no longer saved to a temporary file but streamed straight into the installer
  (internal install like `adb install -r -f`); fallback download from raw.githubusercontent.com and precise error
  messages (download or install).
- Settings → Diagnostics: **Salva log** (save log) button, also to a USB stick.
- Media: one button per source instead of the ‹ RADIO › arrows; bigger artwork and controls;
  **FM / DAB** now work (they resume the last station on that band); AM removed.
- Apps button in the bottom bar and back arrow on the Apps page removed: swipe between pages.
- New gear icon for Settings (bottom bar and apps) and for the launcher settings.

#### 0.3.1
- Radio: the play/pause button now shows the real state and the radio resumes after a pause
  (pause and resume work like the original home).
- Navigator: **Open with** row in the Map panel (MG, CarPlay/Android Auto, installed Waze/Google Maps)
  and a **default navigator** choice in the settings (Auto = phone when connected, otherwise MG).
- README in Italian and English.

#### 0.3.0
- New 360° camera icon, in the bottom bar and in the app grid.
- Outside temperature next to the charging status.
- Home and Apps as horizontally swipeable pages.
- Accent colour removed: all buttons and icons share the same colour. Unnecessary captions removed.
- Media: radio by default, redesigned panel, FM/DAB favourites with station logos
  (DAB from the station, FM from radio-browser.info, otherwise initials).
- Navigator: the launcher receives the navigation service notifications, like the original home.
- Diagnostics on logcat and to a file. GitHub token field removed (public repository).

#### 0.2.0
- Full screen; starts at power-on like the original home.
- Radio correctly detected; Map panel updates when guidance starts, with next manoeuvre.
- No temperature bounce on the first tap; fan control in the bottom bar.
- Choose which installed apps to show (**Modifica**); updates from GitHub in the settings.

#### 0.1.0 — first version
- Tesla-style home: range, percentage, battery bar, charging and V2L status; recolourable MG4.
- Map, Media and CarPlay/Android Auto tabs; bottom bar with climate, mini player and shortcuts.
- App grid with installed apps added automatically; auto, night or day theme; Diagnostics.

</details>
