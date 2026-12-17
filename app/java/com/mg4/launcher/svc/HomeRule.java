package com.mg4.launcher.svc;

/**
 * Di chi è la home (senza Android, provabile a parte). Il launcher prende la home solo se non ce l'ha nessuno, se ce
 * l'ha il sistema o la home MG, o se l'utente accende l'interruttore. Un altro launcher scelto dall'utente resta al suo
 * posto, e se Android deve ancora chiedere quale usare la domanda si lascia a schermo.
 */
public final class HomeRule {
    public enum Action {
        /** è già la nostra */ KEEP,
        /** la prendiamo */ TAKE,
        /** l'utente usa un altro launcher */ LEAVE,
        /** Android sta per chiedere: sceglie l'utente */ ASK
    }

    private HomeRule() {}

    /** true se pkg è un launcher installato dall'utente (non nostro, non MG, non di Android). */
    public static boolean thirdParty(String pkg, String us) {
        return pkg != null && !pkg.isEmpty() && !pkg.equals(us) && !pkg.equals("android")
                && !pkg.startsWith("com.android.") && !pkg.startsWith("com.saicmotor");
    }

    /**
     * @param current   pacchetto che Android aprirebbe ora come home ("android" = finestra di scelta, "" = nessuno)
     * @param chosen    altro launcher usato l'ultima volta come home e ancora installato, oppure null
     * @param others    ci sono altri launcher installati e attivi
     * @param requested l'utente ha appena acceso "usa come home predefinita"
     */
    /**
     * 1.4.6 (punto 2b): esito della riga verifica.avvio. ✗ solo se la home MG è spenta e manca la riserva di Android
     * (rischio di schermo fermo sul logo), oppure se la home dovrebbe essere la nostra e non lo è.
     */
    public static boolean avvioOk(boolean riserva, boolean mgSpenta, boolean dovrebbeNostra, boolean nostra) {
        if (mgSpenta && !riserva) return false;
        return !dovrebbeNostra || nostra;
    }

    public static Action decide(String current, String us, String chosen, boolean others, boolean requested) {
        if (us.equals(current)) return Action.KEEP;
        if (requested) return Action.TAKE;
        if (thirdParty(current, us) || chosen != null) return Action.LEAVE;
        return "android".equals(current) && others ? Action.ASK : Action.TAKE;
    }
}
