# MG4 Launcher — SWI68

<p align="center"><img src="docs/hero.png" alt="MG4 Launcher per l'infotainment SWI68 SAIC 1.0+, tema notte e giorno (simulazione) · MG4 Launcher for the SWI68 SAIC 1.0+ infotainment, night and day theme (mock-up)" width="100%"></p>

<p align="center">
<b>Launcher in stile Tesla per l'infotainment MG4 SWI68 SAIC 1.0+</b><br>
<i>Tesla-style launcher for the MG4 SWI68 SAIC 1.0+ infotainment</i>
</p>

<p align="center">
<a href="releases/MG4Launcher-2.0.0.apk"><img alt="Scarica / Download 2.0.0" src="https://img.shields.io/badge/Scarica%20%2F%20Download-2.0.0-2ea44f?style=for-the-badge&logo=android&logoColor=white"></a>
<a href="https://paypal.me/ErnestoMicco?locale.x=it_IT&country.x=IT"><img alt="Sostieni il progetto con PayPal · Support the project with PayPal" src="https://img.shields.io/badge/Sostieni%20%2F%20Support-PayPal-0070BA?style=for-the-badge&logo=paypal&logoColor=white"></a>
</p>

<p align="center">
🇮🇹 <a href="#italiano">Italiano</a> · 🇬🇧 <a href="#english">English</a> ·
<a href="#quale-versione-installare--which-version-should-i-install">Quale versione? / Which version?</a> ·
<a href="#versioni">Novità</a> / <a href="#changelog">What's new</a>
</p>

> ⚠️ **Compatibilità / Compatibility:** solo infotainment **SWI68 SAIC 1.0+** · only **SWI68 SAIC 1.0+** infotainment.
> Provato su **MG4 Luxury MY22 R69**; dovrebbe funzionare su tutte le versioni con radio SAIC 1.0+.
> <br>Tested on **MG4 Luxury MY22 R69**; it should work on every version with the SAIC 1.0+ radio.

> [!CAUTION]
> **Progetto amatoriale e non ufficiale**, non affiliato a MG Motor o SAIC Motor. Sostituisce la schermata principale
> dell'infotainment: installalo e usalo **a tuo rischio**, ad auto ferma. Può far decadere la garanzia dell'infotainment.
>
> **Hobby project, not official**, not affiliated with MG Motor or SAIC Motor. It replaces the infotainment home screen:
> install and use it **at your own risk**, with the car stopped. It may void the infotainment warranty.

---

## Schermate / Screenshots

<p align="center"><img src="docs/home-1.0.4-ricarica.gif" alt="Animazione di ricarica (simulazione) · Charging animation (mock-up)" width="100%"></p>

<table>
<tr>
<td width="50%" valign="top"><img src="docs/home-1.4.4-cerchi.png" alt="I colori e i quattro cerchi" width="100%"><br>
<sub><b>I colori e i quattro cerchi</b> · <i>Colours and the four wheel designs</i></sub></td>
<td width="50%" valign="top"><img src="docs/home-1.4.3-telefono.png" alt="Android Auto e CarPlay" width="100%"><br>
<sub><b>Android Auto e CarPlay</b> · <i>Android Auto and CarPlay</i></sub></td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/home-1.2.0-guida-notte.png" alt="Comandi di guida" width="100%"><br>
<sub><b>Comandi di guida</b> · <i>Driving controls</i></sub></td>
<td width="50%" valign="top"><img src="docs/clima-1.3.0-notte.png" alt="Menu Clima" width="100%"><br>
<sub><b>Menu Clima</b> · <i>Climate menu</i></sub></td>
</tr>
<tr>
<td width="50%" valign="top"><img src="docs/tendina-1.3.0-notte.png" alt="Tendina dall'alto" width="100%"><br>
<sub><b>Tendina dall'alto</b> · <i>Top panel</i></sub></td>
<td width="50%" valign="top"><img src="docs/home-1.4.2-temi.png" alt="Temi stagionali" width="100%"><br>
<sub><b>Temi stagionali</b> · <i>Seasonal themes</i></sub></td>
</tr>
</table>

<sub>Simulazioni della grafica, valori di esempio · Design mock-ups, example values.</sub>

---

## Quale versione installare? / Which version should I install?

I quattro launcher hanno le stesse funzioni ma **non sono intercambiabili** · The four launchers have the same features but are **not interchangeable**.

| Software | Auto / Car | Launcher |
|---|---|---|
| **SWI68 SAIC 1.0+** | MG4 | **questo · this one** |
| **SWI69 Color Radio** | MG4 MY23 | [Mg4-Launcher-SWI69](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI69) |
| **SWI132** | MG4 MY24 | [Mg4-Launcher-SWI132](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI132) |
| **SWI133** | MG4 Luxury MY24 | [Mg4-Launcher-SWI133](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI133) |

Per sapere quale hai / To find yours: `adb shell getprop ro.build.mt2712.version`. Se installi quello sbagliato, il launcher
avvisa e non si collega all'auto · If you install the wrong one, the launcher warns you and does not connect to the car.

---

## Video recensione / Video review

<a href="https://youtu.be/JKZ0N3Lr7FI"><img width="480" alt="Video recensione di MG4 Launcher su YouTube · MG4 Launcher video review on YouTube" src="https://img.youtube.com/vi/JKZ0N3Lr7FI/hqdefault.jpg" /></a>

---

## Italiano

Sostituisce la schermata principale dell'infotainment con una più chiara e con comandi grandi. L'app originale **non viene modificata**: puoi tornarci quando vuoi.

**Indice:** [Cosa fa](#cosa-fa) · [Installazione](#installazione) · [Aggiornamenti](#aggiornamenti) · [Tornare alla home MG](#tornare-alla-home-mg) · [Problemi](#segnalare-un-problema) · [Sostieni](#sostieni-il-progetto) · [Versioni](#versioni) · [Ringraziamenti](#ringraziamenti--thanks)

### Cosa fa

- **Auto e batteria:** autonomia, percentuale, orologio, temperatura esterna, pneumatici. La tua MG4 in 8 colori e con quattro cerchi, con l'animazione quando ricarichi.
- **Mappa:** indicazioni del navigatore MG, ricerca della destinazione, Casa e Lavoro, oppure Waze e Google Maps se installati.
- **Media:** radio FM/DAB con i loghi delle stazioni, USB, Bluetooth, Android Auto e CarPlay.
- **Barra in basso:** temperatura da 17 (LO) a 33 (HI), ventola, sedili e volante riscaldati, fendinebbia, telefono, 360°. Compaiono solo i comandi che l'auto ha.
- **Guida:** modalità di guida, recupero, LKA, One Pedal e profili di guida.
- **Gesti:** indietro e home dal bordo basso, tendina dall'alto, menu rapido.
- **Aspetto:** tema giorno e notte, tre dimensioni dei comandi, guida a destra o a sinistra, temi stagionali.
- **8 lingue:** italiano, inglese, spagnolo, tedesco, portoghese, francese, turco e polacco.

Le impostazioni si aprono tenendo premuta l'auto.

### Installazione

**Da chiavetta USB**
1. Scarica l'APK con il pulsante in alto e copialo su una chiavetta **FAT32** o **exFAT**.
2. Nell'auto apri un file manager e tocca l'APK.
3. Se Android lo chiede, attiva **Consenti da questa fonte**, torna indietro e tocca **Installa**.
4. Premi **Home**, scegli **MG4 Launcher** e poi **Sempre**.

**Da computer, con [adb](https://developer.android.com/tools/releases/platform-tools)**

```bash
adb install -r -f MG4Launcher-2.0.0.apk
adb shell cmd package set-home-activity com.mg4.launcher/.MainActivity
```

Se installi più launcher, Android chiede quale usare: la tua scelta viene rispettata.

### Aggiornamenti

Il launcher controlla da solo se c'è una versione nuova. In Wi-Fi la scarica; con la connessione dati dell'auto prima chiede.
Con [MG4 Store](https://github.com/ernestomicco2026-cell/store), già incluso, installi e aggiorni anche le altre app MG4.

### Tornare alla home MG

- **Per un momento:** Impostazioni → **Apri la home originale MG**.
- **Per l'assistenza:** Impostazioni → Sistema → **Modalità officina**, per 1, 3 o 7 giorni.
- **Disinstallare:** usa sempre Impostazioni → Sistema → **Disinstalla**, mai il menu App di Android.

Se l'auto resta su «Smartphone starting», installa da chiavetta [MG4 Ripristino Home](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI68/raw/main/releases/MG4HomeRescue-1.0.apk) e aprila: riaccende la home originale.

#### Se l'auto resta bloccata sul logo MG

Procedura di recupero scoperta e condivisa da **[Skittle6938](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI69/issues/15)** (autore di MG4Dash), che ringraziamo. Serve una **tastiera USB con il tasto multimediale Volume giù**.

1. Collega la tastiera alla porta **USB-A** (quella grande e rettangolare). L'infotainment ignora le lettere: funziona solo il tasto Volume giù della tastiera, non quelli dell'auto.
2. Riavvia lo schermo tenendo premuto il tasto **Home**.
3. Appena riparte, durante l'avvio, premi **Volume giù** sulla tastiera: su un'auto è servito premerlo velocemente più volte per circa 30 secondi, su un'altra tenerlo premuto. Se il tasto è condiviso con un'altra funzione (spesso F2 o F3), tieni premuto anche **Fn**.
4. L'infotainment parte in **modalità provvisoria** (scritta «Safe mode» in basso a sinistra). In questo passaggio non viene cancellato niente.
5. Apri le impostazioni di Android come per installare le app e scegli di nuovo un launcher come home, oppure disinstalla quello che dà problemi. In alternativa puoi fare il ripristino dei dati di fabbrica, che però **cancella tutto**.
6. Riavvia l'auto normalmente.

### Segnalare un problema

Apri una [segnalazione](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI68/issues) e scrivi quando è successo. Se puoi, prima tocca **Salva log** in
Impostazioni → Sistema → Prove e diagnostica. Il launcher invia log tecnici senza dati personali; l'invio si spegne nella stessa pagina.

### Sostieni il progetto

MG4 Launcher è e resterà **gratuito**. Se ti è utile puoi lasciare un'offerta **volontaria**, senza importo minimo: anche
**2 €** sono un aiuto prezioso. Lo sono anche una stella al repository o una segnalazione. Grazie!

[![Offrimi un caffè con PayPal](https://img.shields.io/badge/Offrimi%20un%20caff%C3%A8-PayPal-0070BA?style=for-the-badge&logo=paypal&logoColor=white)](https://paypal.me/ErnestoMicco?locale.x=it_IT&country.x=IT)

### Versioni

#### 2.0.0
Correzioni
- Avvio: tolta la schermata di attesa dei primi secondi. Derivava da MG4Dash e, con entrambe le app installate, può essere la causa del blocco sul logo MG segnalato da due auto. Nei primi secondi ora si vede la schermata di attesa di Android
- Altri launcher: se scegli un altro launcher come home, MG4 Launcher non si rimette al suo posto. Quando ne installi uno nuovo, la domanda di Android su quale usare resta a te. Per tornare a MG4 Launcher: Impostazioni › Sistema › *Usa come home predefinita*
- Accensione con la retromarcia inserita: se il launcher si apre prima che la marcia sia letta, si toglie da davanti alla telecamera
- Avvio sicuro: la schermata della home MG si disattiva solo se Android ha la sua schermata di attesa; altrimenti resta attiva
- Salvavita riscritto: se il launcher si chiude più volte di fila appena aperto, la home MG si riattiva da sola

Le versioni precedenti sono in [`CHANGELOG.md`](CHANGELOG.md).

---

## English

It replaces the infotainment home screen with a clearer one and large controls. The original app is **not modified**: you can go back whenever you want.

**Contents:** [Features](#features) · [Installation](#installation) · [Updates](#updates) · [Going back](#going-back-to-the-mg-home) · [Problems](#reporting-a-problem) · [Support](#support-the-project) · [Changelog](#changelog) · [Thanks](#ringraziamenti--thanks)

### Features

- **Car and battery:** range, percentage, clock, outside temperature, tyres. Your MG4 in 8 colours and with four wheel designs, animated while charging.
- **Map:** MG navigator directions, destination search, Home and Work, or Waze and Google Maps if installed.
- **Media:** FM/DAB radio with station logos, USB, Bluetooth, Android Auto and CarPlay.
- **Bottom bar:** temperature from 17 (LO) to 33 (HI), fan, heated seats and steering wheel, fog lights, phone, 360°. Only the controls your car has are shown.
- **Driving:** drive modes, regeneration, LKA, One Pedal and driving profiles.
- **Gestures:** back and home from the bottom edge, top panel, quick menu.
- **Appearance:** day and night theme, three control sizes, right- or left-hand drive, seasonal themes.
- **8 languages:** Italian, English, Spanish, German, Portuguese, French, Turkish and Polish.

Press and hold the car to open the settings.

### Installation

**From a USB stick**
1. Download the APK with the button at the top and copy it to a **FAT32** or **exFAT** stick.
2. In the car, open a file manager and tap the APK.
3. If Android asks, enable **Allow from this source**, go back and tap **Install**.
4. Press **Home**, choose **MG4 Launcher** and then **Always**.

**From a computer, with [adb](https://developer.android.com/tools/releases/platform-tools)**

```bash
adb install -r -f MG4Launcher-2.0.0.apk
adb shell cmd package set-home-activity com.mg4.launcher/.MainActivity
```

If you install more than one launcher, Android asks which one to use: your choice is respected.

### Updates

The launcher checks for new versions by itself. On Wi-Fi it downloads them; on the car's mobile data it asks first.
With [MG4 Store](https://github.com/ernestomicco2026-cell/store), already included, you can also install and update the other MG4 apps.

### Going back to the MG home

- **For a moment:** Settings → **Open the original MG home**.
- **For the workshop:** Settings → System → **Workshop mode**, for 1, 3 or 7 days.
- **Uninstalling:** always use Settings → System → **Uninstall**, never the Android Apps menu.

If the car stays on "Smartphone starting", install [MG4 Ripristino Home](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI68/raw/main/releases/MG4HomeRescue-1.0.apk) from a USB stick and open it: it turns the original home back on.

#### If the car is stuck on the MG logo

Recovery procedure discovered and shared by **[Skittle6938](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI69/issues/15)** (author of MG4Dash), with our thanks. You need a **USB keyboard with a Volume down media key**.

1. Plug the keyboard into the **USB-A** port (the larger, rectangular one). The head unit ignores the letter keys: only the keyboard's Volume down key works, not the car's volume buttons.
2. Restart the screen by holding the **Home** button.
3. As soon as it restarts, press **Volume down** on the keyboard during start-up: on one car it worked by pressing it quickly again and again for about 30 seconds, on another by holding it down. If the key is shared with another function (often F2 or F3), hold **Fn** as well.
4. The head unit starts in **safe mode** ("Safe mode" at the bottom left). Nothing is erased at this step.
5. Open Android's settings the same way as when installing apps and set a launcher as the home app again, or uninstall the one causing the problem. Alternatively you can do a factory reset, which **erases everything**.
6. Restart the car normally.

### Reporting a problem

Open an [issue](https://github.com/ernestomicco2026-cell/Mg4-Launcher-SWI68/issues) and say when it happened. If you can, first tap **Save log** in
Settings → System → Tests and diagnostics. The launcher sends technical logs with no personal data; you can turn this off on the same page.

### Support the project

MG4 Launcher is and will stay **free**. If you find it useful you can leave a **voluntary** donation, with no minimum amount:
even **€2** is a precious help. So are a star on the repository or a bug report. Thank you!

[![Buy me a coffee with PayPal](https://img.shields.io/badge/Buy%20me%20a%20coffee-PayPal-0070BA?style=for-the-badge&logo=paypal&logoColor=white)](https://paypal.me/ErnestoMicco?locale.x=it_IT&country.x=IT)

### Changelog

#### 2.0.0
Fixes
- Start-up: the waiting screen of the first seconds has been removed. It was derived from MG4Dash and, with both apps installed, it may be the cause of the freeze on the MG logo reported on two cars. Android's own waiting screen is now shown during the first seconds
- Other launchers: if you choose another launcher as home, MG4 Launcher does not take its place back. When you install a new one, Android's question about which one to use is left to you. To go back to MG4 Launcher: Settings › System › *Use as default home*
- Starting with reverse engaged: if the launcher opens before the gear is read, it moves away from in front of the camera
- Reliable start: the MG home screen is turned off only if Android has its own waiting screen; otherwise it stays on
- Crash safeguard rewritten: if the launcher closes several times in a row right after opening, the MG home turns back on by itself

Earlier versions are in [`CHANGELOG.md`](CHANGELOG.md).

---

## Ringraziamenti / Thanks

- **[sommistica](https://github.com/sommistica):** icone delle manovre e comandi dell'aria nel menu Clima · manoeuvre icons and airflow controls in the Climate menu.
- **[lukeet332](https://github.com/lukeet332):** telecamera degli indicatori, gesti che seguono il dito, suoni, nomi DAB britannici · indicator camera, gestures that follow your finger, sounds, UK DAB labels.
- **[SliDeeN](https://github.com/SliDeeN/MG4Control)** (MG4 Control) e · and **[Tommasov](https://github.com/Tommasov/MG4_Swipe)** (MG4 Swipe): alcune idee su guida e gesti · some ideas about driving and gestures.
- **Tutti gli utenti** che mandano log e segnalazioni · **All the users** who send logs and reports.

## Crediti e licenza / Credits and license

**IT:** MG4 Launcher è software libero: dalla versione 2.0.0 il codice è pubblicato con licenza [GNU GPL-3.0](LICENSE). Puoi usarlo, studiarlo, modificarlo e ridistribuirlo, a condizione di mantenere la stessa licenza, i crediti e il codice sorgente pubblico. È fornito senza alcuna garanzia. Copyright © 2026 Ernesto Micco e gli autori dei contributi. La licenza non riguarda marchi, loghi e materiali di terzi (MG, SAIC, emittenti radio), che restano dei rispettivi proprietari, né MG4 Store incluso nell'APK, che è un programma separato.

**EN:** MG4 Launcher is free software: from version 2.0.0 on, the code is released under the [GNU GPL-3.0](LICENSE) license. You may use, study, modify and redistribute it, provided you keep the same license, the credits and the source code public. It comes with no warranty. Copyright © 2026 Ernesto Micco and the authors of the contributions. The license does not cover third-party trademarks, logos and materials (MG, SAIC, radio stations), which belong to their owners, nor the MG4 Store bundled in the APK, which is a separate program.

**IT:** Le versioni dalla 0.9.6 alla 1.4.5 contengono una schermata di avvio e un salvavita dei crash derivati da [MG4Dash](https://github.com/Skittle6938/MG4Dash) di Skittle6938, pubblicato con licenza GPL-3.0, e modificati. Quelle versioni sono coperte dalla stessa licenza: il testo è in [`licenses/GPL-3.0.txt`](licenses/GPL-3.0.txt), i dettagli in [`licenses/MG4Dash.md`](licenses/MG4Dash.md), i sorgenti nella cronologia di questo repository. Dalla 2.0.0 quel codice non c'è più.

**EN:** Versions 0.9.6 to 1.4.5 include a start-up screen and a crash safeguard derived from [MG4Dash](https://github.com/Skittle6938/MG4Dash) by Skittle6938, released under the GPL-3.0, with changes. Those versions are covered by the same license: the text is in [`licenses/GPL-3.0.txt`](licenses/GPL-3.0.txt), the details in [`licenses/MG4Dash.md`](licenses/MG4Dash.md), the source code in the history of this repository. From 2.0.0 on, that code is no longer included.
