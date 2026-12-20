// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher;

/**
 * 1.4.3: funzioni che si accendono o spengono cambiando solo una costante (il codice resta, con le sue prove).
 */
public final class Features {
    private Features() {}

    /**
     * 1.4.3 (punto 5, decisione di Ernesto): Android Auto / CarPlay nel riquadro mappe (dal launcher o con MG4Link)
     * NASCOSTO per ora: con Android Auto l'immagine restava spesso deformata, con grandi zone nere. Con false:
     * la voce sparisce dalle impostazioni, la preferenza salvata resta ma non si legge, non si crea lo schermo virtuale
     * della proiezione e AllGo/MG4Link non partono nel riquadro. NavWindow, TileMeasure e le loro prove restano: per
     * riaccendere basta mettere true.
     */
    public static final boolean PROJECTION_TILE = false;
}
