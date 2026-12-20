// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/**
 * 1.4.3 (punto 4, issue SWI68 #69): posizione del brano di CarPlay / Android Auto, SENZA Android (si prova con tests/).
 * <p>
 * Regole della 1.4.0 (punto 5): la barra avanza da sola dall'ultima posizione valida; torna indietro solo se cambia il
 * brano, oppure se la posizione nuova è aggiornata davvero (ora di aggiornamento più recente) e diversa di oltre 3 s; una
 * posizione rimandata a 0 con lo stesso brano in riproduzione non conta.
 * <p>
 * In più (1.4.3): AllGo per Android Auto manda SEMPRE posizione 0 con un'ora di aggiornamento nuova, e la barra restava
 * tra 0:00 e 0:02. Se con lo stesso brano in riproduzione arrivano 2 posizioni 0 di fila a più di 2 s di distanza, la
 * posizione di quel collegamento è «non affidabile»: da lì la barra avanza con l'orologio del launcher dall'inizio del
 * brano (pausa = ferma, brano nuovo = 0, salto dall'auto = si riparte da quel punto se la posizione diventa &gt; 0).
 * Tutti i tempi in ms dello stesso orologio (elapsedRealtime), passati da chi chiama.
 */
public final class TrackClock {
    static final long BACK_MS = 3000, ZERO_GAP_MS = 2000;

    private String source = "";
    private String track;
    private long accPos = -1, accAt, accUpd;
    private float speed = 1f;
    private boolean playing;
    private int ignored;
    // --- 1.4.3: posizione non affidabile di questo collegamento ---
    private boolean unreliable;
    private long zeroAt = -1, lastSent = -1, zeroUpd;
    /** Ultima riga di log decisa (null = niente da scrivere); chi chiama la scrive e la azzera. */
    public String log;

    public boolean unreliable() {
        return unreliable;
    }

    /**
     * Nuova lettura dello stato della sessione.
     *
     * @param src     sorgente («CarPlay» / «Android Auto»): se cambia, è un collegamento nuovo
     * @param title   titolo del brano (solo per riconoscerlo, mai nel log)
     * @param dur     durata (ms), ≤ 0 se manca
     * @param sent    posizione inviata dalla sessione (ms), &lt; 0 se manca
     * @param raw     posizione calcolata come Android (inviata + tempo passato se suona), &lt; 0 se manca
     * @param upd     ora dell'ultimo aggiornamento della posizione (0 = mai)
     * @param sp      velocità
     * @param play    in riproduzione
     * @param now     adesso
     * @param state   stato della sessione (solo per il log)
     */
    public synchronized long next(String src, String title, long dur, long sent, long raw, long upd, float sp, boolean play, long now, int state) {
        log = null;
        String s = src == null ? "" : src;
        if (!s.equals(source)) {   // collegamento nuovo (o altra sorgente): si riparte da capo
            source = s;
            unreliable = false;
            zeroAt = -1;
            zeroUpd = 0;
            track = null;
        }
        String key = s + "|" + title + "|" + dur;
        String info = s + " · posizione " + (raw < 0 ? "?" : raw / 1000 + " s") + " (inviata " + Math.max(-1, sent / 1000)
                + " s) · durata " + (dur > 0 ? dur / 1000 + " s" : "?") + " · velocità " + sp + " · aggiornata "
                + (upd > 0 ? (now - upd) + " ms fa" : "mai") + " · stato " + state;
        boolean newTrack = !key.equals(track);
        if (unreliable) return clock(key, newTrack, dur, sent, play, now, info);
        // 1.4.3: 2 posizioni 0 di fila a più di 2 s, stesso brano in riproduzione → non affidabile
        // conta solo uno 0 con un'ora di aggiornamento NUOVA (come fa AllGo): uno 0 solo, poi la posizione che avanza da sé
        // con la stessa ora (sessione normale a inizio brano), non è «non affidabile» (revisione 1.4.3)
        if (!newTrack && play && sent == 0 && zeroAt >= 0 && upd <= zeroUpd) {
            // stesso 0 di prima: niente
        } else if (!newTrack && play && sent == 0) {
            if (zeroAt >= 0 && now - zeroAt > ZERO_GAP_MS) {
                unreliable = true;
                long from = Math.max(0, playing ? accPos + (long) ((now - accAt) * speed) : accPos);
                if (dur > 0) from = Math.min(from, dur);
                accept(from, now, accUpd, 1f, true);
                log = "non affidabile (2 posizioni 0 di fila a " + (now - zeroAt) + " ms con lo stesso brano in riproduzione): "
                        + "la barra avanza con l'orologio del launcher da " + from / 1000 + " s · " + info;
                return from;
            }
            if (zeroAt < 0) zeroAt = now;
            zeroUpd = upd;
        } else if (sent > 0 || newTrack) {
            zeroAt = -1;
            zeroUpd = 0;
        }
        if (newTrack || accPos < 0 || raw < 0) {
            track = key;
            accept(raw, now, upd, sp, play);
            if (newTrack) {
                ignored = 0;
                log = "brano nuovo · " + info;
            }
            return raw;
        }
        long predicted = playing ? accPos + (long) ((now - accAt) * speed) : accPos;
        if (dur > 0) predicted = Math.min(predicted, dur);
        if (raw >= predicted - 1000) {   // avanti, o quasi uguale: va bene
            accept(raw, now, upd, sp, play);
            return raw;
        }
        boolean fresher = upd > accUpd;
        boolean bigJump = predicted - raw > BACK_MS;
        boolean toZero = sent == 0 && play && predicted > BACK_MS;
        if (fresher && bigJump && !toZero) {
            accept(raw, now, upd, sp, play);
            log = "indietro (aggiornata davvero, spostata dall'utente?) da " + predicted / 1000 + " s · " + info;
            return raw;
        }
        ignored++;
        if (ignored == 1 || ignored == 10 || ignored % 100 == 0)   // una riga, non a ogni lettura
            log = "indietro IGNORATA ×" + ignored + " (resta " + predicted / 1000 + " s"
                    + (toZero ? ": rimandata a 0 con lo stesso brano" : !fresher ? ": aggiornamento non più recente" : ": meno di 3 s") + ") · " + info;
        accept(predicted, now, accUpd, sp, play);
        return predicted;
    }

    /** 1.4.3: posizione con l'orologio del launcher (posizione non affidabile). */
    private long clock(String key, boolean newTrack, long dur, long sent, boolean play, long now, String info) {
        if (newTrack) {
            track = key;
            ignored = 0;
            lastSent = sent;
            accept(Math.max(0, sent), now, 0, 1f, play);
            log = "brano nuovo (orologio del launcher) · " + info;
            return Math.max(0, sent);
        }
        long pos = playing ? accPos + (now - accAt) : accPos;
        if (sent > 0 && sent != lastSent) pos = sent;   // salto dall'auto: si riparte da quel punto
        lastSent = sent;
        if (dur > 0) pos = Math.min(pos, dur);
        accept(pos, now, 0, 1f, play);
        return pos;
    }

    private void accept(long pos, long now, long upd, float sp, boolean play) {
        accPos = pos;
        accAt = now;
        accUpd = upd;
        speed = sp;
        playing = play;
    }
}
