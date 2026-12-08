# Modello MG4: X di chiusura e ingranaggio delle impostazioni

Regola di Ernesto (08/12): la X e l'ingranaggio del launcher sono il modello per tutte le app MG4. Le altre app li
copiano uguali. Immagine: `docs/modello-x-ingranaggio.png`.

## Pulsante

| | Valore |
|---|---|
| Forma | cerchio pieno |
| Misura | 64 × 64 dp (schermo 1920×720, densità 160: 1 dp = 1 px) |
| Icona | 30 × 30 dp, al centro |
| Tratto | 1,8 su viewport 24 (= 2,25 dp a 30 dp), punte e giunti arrotondati, nessun riempimento |
| Effetto al tocco | lo stesso «pressable» delle altre superfici (lieve scurimento) |
| Descrizione per l'accessibilità | «Chiudi» / «Impostazioni» nella lingua scelta |

## Colori

| Tema | Sfondo del cerchio | Icona |
|---|---|---|
| Giorno | `#F1F3F5` (chip) | `#111318` (testo) |
| Notte | `#1E2126` (chip) | `#F2F3F5` (testo) |

## Posizione e margini

- **X**: in alto a destra, nella riga del titolo della pagina, allineata al margine destro del contenuto. Nel launcher il
  contenuto ha 44 dp di margine a destra e 34 dp in alto, quindi la X sta a 44 dp dal bordo destro e a 34 dp da quello
  in alto del pannello. Il titolo a sinistra occupa il resto della riga ed è centrato in verticale con la X.
- **Ingranaggio**: in alto a destra della barra in cui si trova (tendina dall'alto, pagina delle app), ultimo elemento
  della riga e centrato in verticale. A sinistra ha almeno 12 dp di spazio dall'elemento precedente.
- Mai due pulsanti di questo tipo attaccati: tra due cerchi almeno 12 dp.

## Disegno vettoriale (Android VectorDrawable)

`ic_close.xml`

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:pathData="M6 6l12 12M18 6L6 18" android:fillColor="#00000000" android:strokeColor="#FFFFFFFF"
        android:strokeWidth="1.8" android:strokeLineCap="round" android:strokeLineJoin="round"/>
</vector>
```

`ic_gear.xml`

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="24" android:viewportHeight="24">
    <path android:pathData="M10.14 4.53 L10.31 1.84 L13.69 1.84 L13.86 4.53 L15.97 5.40 L17.99 3.62 L20.38 6.01 L18.60 8.03 L19.47 10.14 L22.16 10.31 L22.16 13.69 L19.47 13.86 L18.60 15.97 L20.38 17.99 L17.99 20.38 L15.97 18.60 L13.86 19.47 L13.69 22.16 L10.31 22.16 L10.14 19.47 L8.03 18.60 L6.01 20.38 L3.62 17.99 L5.40 15.97 L4.53 13.86 L1.84 13.69 L1.84 10.31 L4.53 10.14 L5.40 8.03 L3.62 6.01 L6.01 3.62 L8.03 5.40Z"
        android:fillColor="#00000000" android:strokeColor="#FFFFFFFF" android:strokeWidth="1.8"
        android:strokeLineCap="round" android:strokeLineJoin="round"/>
    <path android:pathData="M12 8.6a3.4 3.4 0 1 0 0 6.8a3.4 3.4 0 1 0 0-6.8z" android:fillColor="#00000000"
        android:strokeColor="#FFFFFFFF" android:strokeWidth="1.8" android:strokeLineCap="round" android:strokeLineJoin="round"/>
</vector>
```

Il colore bianco del disegno si cambia con il tema (`setColorFilter` / tint) al colore «testo» della tabella.

## Nel codice del launcher

```java
// X delle impostazioni
Ui.iconButton(c, t, R.drawable.ic_close, t.text, t.chip, 64, 30, 32, L.s(R.string.close), v -> chiudi());
// ingranaggio (pagina delle app; nella tendina dall'alto: stesso cerchio da 64 dp, raggio 32, icona 30)
Ui.iconButton(c, t, R.drawable.ic_gear, t.text, t.chip, 64, 30, 32, L.s(R.string.settings_desc), v -> apriImpostazioni());
```

## Tutte le altre icone

Stesso stile: viewport 24 (o 48 con i numeri raddoppiati), tratto 1,8 (3,6 su 48), punte e giunti arrotondati, colore
dal tema. Foglio completo giorno e notte nel resoconto della 1.3.9.
