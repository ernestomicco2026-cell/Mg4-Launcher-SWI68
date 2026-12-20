// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

/** 1.4.4 (punto 1): ACC/TJA nei profili. Profili automatici in marcia: alla P; scelti a mano: subito; mai in R. */
public class ProfileAccLogicCheck {
    static int fails;
    static final int P = 1, R = 2, N = 3, D = 4, NO = Integer.MIN_VALUE;

    static void check(String name, boolean ok, String why) {
        System.out.println((ok ? "OK   " : "NO   ") + name + (ok ? "" : " · " + why));
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        check("automatico in marcia (D, 50 km/h): rimandato alla P", ProfileAccLogic.decide(false, 50f, D) == ProfileAccLogic.AT_P_AUTO, "");
        check("automatico fermo in D: rimandato alla P", ProfileAccLogic.decide(false, 0f, D) == ProfileAccLogic.AT_P_AUTO, "");
        check("automatico fermo in P: subito", ProfileAccLogic.decide(false, 0f, P) == ProfileAccLogic.NOW, "");
        check("automatico velocità non letta: alla P", ProfileAccLogic.decide(false, Float.NaN, P) == ProfileAccLogic.AT_P_AUTO, "");
        check("a mano in marcia (D): subito", ProfileAccLogic.decide(true, 80f, D) == ProfileAccLogic.NOW, "");
        check("a mano in N: subito", ProfileAccLogic.decide(true, 10f, N) == ProfileAccLogic.NOW, "");
        check("a mano in R: mai (alla P)", ProfileAccLogic.decide(true, 0f, R) == ProfileAccLogic.AT_P_REVERSE, "");
        check("automatico in R: mai", ProfileAccLogic.decide(false, 0f, R) == ProfileAccLogic.AT_P_REVERSE, "");
        check("a mano marcia non letta in movimento: no", ProfileAccLogic.decide(true, 30f, NO) == ProfileAccLogic.AT_P_UNREADABLE, "");
        check("a mano marcia 7 (non valida) in movimento: no", ProfileAccLogic.decide(true, 30f, 7) == ProfileAccLogic.AT_P_UNREADABLE, "");
        check("a mano marcia non letta e velocità non letta: no", ProfileAccLogic.decide(true, Float.NaN, NO) == ProfileAccLogic.AT_P_UNREADABLE, "");
        check("a mano marcia non letta ma ferma: subito", ProfileAccLogic.decide(true, 0f, NO) == ProfileAccLogic.NOW, "");
        check("testi per il log", ProfileAccLogic.why(ProfileAccLogic.AT_P_AUTO).equals("profilo automatico in marcia")
                && ProfileAccLogic.why(ProfileAccLogic.AT_P_REVERSE).equals("leva in R"), "");
        System.out.println(fails == 0 ? "TUTTE OK" : fails + " PROVE NON RIUSCITE");
        System.exit(fails == 0 ? 0 : 1);
    }
}
