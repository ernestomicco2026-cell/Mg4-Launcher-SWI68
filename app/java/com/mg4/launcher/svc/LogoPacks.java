// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright © 2026 ernestomicco2026-cell e gli autori dei contributi
package com.mg4.launcher.svc;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Pacchetti dei loghi radio per paese (loghi/&lt;CC&gt;.zip + loghi/indice.json del repository).
 * <ul>
 *   <li>si scaricano appena c'è rete per i paesi scelti (automatico = paese del sistema), si controlla lo SHA-256,
 *   si estraggono nella memoria dell'app e restano per sempre: poi funzionano senza rete;</li>
 *   <li>gli aggiornamenti si controllano al massimo una volta alla settimana, oppure con "Aggiorna";</li>
 *   <li>da chiavetta: MG4Launcher/loghi/&lt;CC&gt;.zip si installa senza internet (dopo conferma).</li>
 * </ul>
 * Ogni pacchetto contiene un file per stazione (nome normalizzato, .webp o .png) e alias.txt (nome trasmesso = file).
 */
public final class LogoPacks {
    /** Indirizzo dei pacchetti: le altre versioni del launcher cambiano solo questa riga. */
    public static final String BASE_URL = "https://raw.githubusercontent.com/ernestomicco2026-cell/Mg4-Launcher-SWI68/main/loghi/";
    public static final String AUTO = "auto";
    private static final long WEEK_MS = 7L * 24 * 3600 * 1000;
    private static final long RETRY_MS = 30 * 60_000L;
    private static final String PREFS = "loghi_pacchetti";

    /** Lingua del launcher -> paese, quando il sistema non indica la regione. */
    private static final Map<String, String> LANG_COUNTRY = new HashMap<>();

    static {
        String[][] m = {{"it", "IT"}, {"en", "GB"}, {"es", "ES"}, {"de", "DE"}, {"pt", "PT"}, {"fr", "FR"}, {"tr", "TR"}, {"pl", "PL"}};
        for (String[] x : m) LANG_COUNTRY.put(x[0], x[1]);
    }

    /** Paesi disponibili (stesso elenco dei pacchetti; i nomi si prendono dal sistema nella lingua del launcher). */
    public static final String[] COUNTRIES = {"AD", "AL", "AT", "AX", "BA", "BE", "BG", "BY", "CH", "CY", "CZ", "DE", "DK",
            "EE", "ES", "FI", "FO", "FR", "GB", "GI", "GR", "HR", "HU", "IE", "IM", "IS", "IT", "LI", "LT", "LU", "LV", "MC",
            "MD", "ME", "MK", "MT", "NL", "NO", "PL", "PT", "RO", "RS", "RU", "SE", "SI", "SK", "SM", "TR", "UA", "VA", "XK",
            // 0.9.6: Australia e Sud America
            "AU", "AR", "BO", "BR", "CL", "CO", "EC", "GY", "PY", "PE", "SR", "UY", "VE"};

    public interface Listener {
        void changed();
    }

    /** Pacchetto installato. */
    public static final class Pack {
        public String cc;
        public int version;
        public long size;
        public int logos;
        public String source = "";
        final Map<String, File> files = new HashMap<>();
        final Map<String, String> alias = new HashMap<>();
    }

    private static volatile LogoPacks instance;

    public static synchronized LogoPacks get(Context c) {
        if (instance == null) instance = new LogoPacks(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    /** 1.3.3: MG4/loghi (cartella comune con MG4 Radio) se usabile, altrimenti la memoria privata come prima. */
    private volatile File root;
    private volatile boolean shared;
    private final File privateRoot;
    private final SharedPreferences sp;
    private final Handler bg;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private volatile Map<String, Pack> packs = new HashMap<>();
    private volatile String status = "";
    private volatile boolean busy;
    private long nextTry;
    /** Zip trovati su chiavetta e non ancora proposti (percorso + dimensione + data). */
    private final Set<String> offered = new LinkedHashSet<>();

    private LogoPacks(Context c) {
        ctx = c;
        privateRoot = new File(c.getFilesDir(), "pacchetti-loghi");
        root = privateRoot;
        //noinspection ResultOfMethodCallIgnored
        root.mkdirs();
        sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        HandlerThread th = new HandlerThread("mg4-logo-packs");
        th.start();
        bg = new Handler(th.getLooper());
        bg.post(this::setupRoot);
        bg.post(this::loadAll);
    }

    // ---- 1.3.3 (blocco 1): cartella comune MG4/loghi -----------------------------------------

    /** Cartella dei pacchetti: comune se si può (con lo spostamento una tantum), altrimenti privata. Thread bg. */
    void setupRoot() {
        if (!SharedMg4.usable(ctx)) {
            root = privateRoot;
            shared = false;
            Diag.put("radio.condivisa.loghi", "memoria privata del launcher (cartella comune non usabile: " + SharedMg4.lastCheck() + ")");
            return;
        }
        File dst = SharedMg4.logos();
        //noinspection ResultOfMethodCallIgnored
        dst.mkdirs();
        if (!sp.getBoolean("spostamento133", false)) {
            if (!moveToShared(dst)) {
                root = privateRoot;   // si riprova al prossimo avvio; intanto si legge la copia privata
                shared = false;
                return;
            }
            sp.edit().putBoolean("spostamento133", true).apply();
        }
        root = dst;
        shared = true;
        Diag.put("radio.condivisa.loghi", "cartella comune " + dst.getPath());
    }

    /**
     * Spostamento una tantum dei pacchetti già scaricati (memoria privata, pacchetti-loghi/) nella cartella comune.
     * Se la cartella ha già un pacchetto dello stesso paese (scritto da MG4 Radio) con versione uguale o più nuova, si
     * tiene quello. Poi la copia privata si toglie. Log radio.condivisa.spostamento.
     */
    private boolean moveToShared(File dst) {
        File[] dirs = privateRoot.listFiles();
        StringBuilder copied = new StringBuilder(), kept = new StringBuilder(), errors = new StringBuilder();
        int nCopied = 0, nKept = 0, nErr = 0, files = 0;
        if (dirs != null) for (File d : dirs) {
            if (!d.isDirectory() || d.getName().length() != 2) continue;
            String cc = d.getName();
            try {
                JSONObject have = SharedMg4.indexEntry(cc);
                int privVer = sp.getInt("ver_" + cc, 0);
                if (new File(dst, cc).isDirectory() && (have == null || have.optInt("versione", 0) >= privVer)) {
                    kept.append(kept.length() == 0 ? "" : ", ").append(cc);
                    nKept++;
                } else {
                    final File src = d;
                    int n = SharedMg4.locked(() -> {
                        int k = SharedMg4.copyDir(src, dst, cc);
                        SharedMg4.putIndex(cc, new JSONObject().put("versione", privVer).put("sha256", sp.getString("sha_" + cc, ""))
                                .put("fonte", sp.getString("src_" + cc, "")));
                        return k;
                    });
                    files += n;
                    copied.append(copied.length() == 0 ? "" : ", ").append(cc);
                    nCopied++;
                }
            } catch (Exception e) {
                nErr++;
                errors.append(errors.length() == 0 ? "" : ", ").append(cc).append(' ').append(e.getClass().getSimpleName());
            }
        }
        if (nErr == 0 && dirs != null) for (File d : dirs) if (d.isDirectory() && d.getName().length() == 2) deleteTree(d);
        Diag.put("radio.condivisa.spostamento", nErr == 0
                ? "fatto: " + nCopied + " pacchetti copiati" + (nCopied > 0 ? " (" + copied + ", " + files + " file)" : "")
                        + " · " + nKept + " già presenti nella cartella comune" + (nKept > 0 ? " (" + kept + ")" : "") + " · memoria privata liberata"
                : "non finito: " + nErr + " errori (" + errors + ") · copiati " + nCopied + " · si riprova al prossimo avvio");
        return nErr == 0;
    }

    /** SHA-256, versione e fonte del pacchetto: dall'indice comune (anche se scritto da MG4 Radio), altrimenti dal launcher. */
    private String metaSha(String cc) {
        JSONObject e = shared ? SharedMg4.indexEntry(cc) : null;
        return e != null && e.has("sha256") ? e.optString("sha256", "") : sp.getString("sha_" + cc, "");
    }

    private int metaVer(String cc) {
        JSONObject e = shared ? SharedMg4.indexEntry(cc) : null;
        return e != null && e.has("versione") ? e.optInt("versione", 0) : sp.getInt("ver_" + cc, 0);
    }

    private String metaSrc(String cc) {
        JSONObject e = shared ? SharedMg4.indexEntry(cc) : null;
        return e != null && e.has("fonte") ? e.optString("fonte", "") : sp.getString("src_" + cc, "");
    }

    /** Pacchetto installato: estrazione, sostituzione e indice insieme, con il blocco della cartella comune. */
    private int installWithMeta(String cc, byte[] zip, String sha, int ver, String src) throws Exception {
        sp.edit().putString("sha_" + cc, sha).putInt("ver_" + cc, ver).putString("src_" + cc, src).apply();
        if (!shared) return install(cc, zip);
        return SharedMg4.locked(() -> {
            int n = install(cc, zip);
            SharedMg4.putIndex(cc, new JSONObject().put("versione", ver).put("sha256", sha).put("fonte", src));
            return n;
        });
    }

    private void removePack(String cc) {
        try {
            if (shared) SharedMg4.locked(() -> {
                deleteTree(new File(root, cc));
                SharedMg4.putIndex(cc, null);
                return null;
            });
            else deleteTree(new File(root, cc));
        } catch (Exception e) {
            Diag.error("loghi.eliminato", cc + ": " + e.getClass().getSimpleName());
        }
        sp.edit().remove("sha_" + cc).remove("ver_" + cc).remove("src_" + cc).apply();
    }

    /** Cartella dei pacchetti in uso (per la diagnostica e le prove). */
    public File folder() {
        return root;
    }

    public boolean isShared() {
        return shared;
    }

    public void addListener(Listener l) {
        synchronized (listeners) {
            listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    private void notifyChanged() {
        main.post(() -> {
            List<Listener> copy;
            synchronized (listeners) {
                copy = new ArrayList<>(listeners);
            }
            for (Listener l : copy) l.changed();
        });
    }

    // ---- scelta del paese ------------------------------------------------------------------

    /** "auto" oppure codici separati da virgola (es. "IT,FR"). */
    public String choice() {
        return sp.getString("paesi", AUTO);
    }

    public void setChoice(String v) {
        com.mg4.launcher.ui.Festive.forgetCountry();   // 2.0.2: la festa del Paese segue subito la nuova scelta
        sp.edit().putString("paesi", v == null || v.isEmpty() ? AUTO : v).apply();
        Diag.put("loghi.paesi", v);
        refresh(true);
    }

    // ---- paese automatico ------------------------------------------------------------------
    //
    // Il firmware MG usa regioni della lingua che non corrispondono al paese (auto italiane "it-CH", francesi "fr-BE"),
    // e il fuso orario non è affidabile: dalla 1.0.0 l'ordine è RDS/DAB → lingua e regione d'accordo → fuso → regione.
    // Le stazioni DAB (identificativo del servizio: paese RDS nei 4 bit alti, ECC se presente) confermano la scelta,
    // oppure la correggono quando il fuso non indica un paese dei pacchetti.

    /** Fuso orario del sistema -> paese (tutti i paesi dei pacchetti; il Kosovo usa Europe/Belgrade). */
    private static final Map<String, String> TZ_COUNTRY = new HashMap<>();

    static {
        String[][] tz = {
                {"AD", "Europe/Andorra"}, {"AL", "Europe/Tirane"}, {"AT", "Europe/Vienna"}, {"AX", "Europe/Mariehamn"},
                {"BA", "Europe/Sarajevo"}, {"BE", "Europe/Brussels"}, {"BG", "Europe/Sofia"}, {"BY", "Europe/Minsk"},
                {"CH", "Europe/Zurich"}, {"CY", "Asia/Nicosia", "Asia/Famagusta", "Europe/Nicosia"},
                {"CZ", "Europe/Prague"}, {"DE", "Europe/Berlin", "Europe/Busingen"}, {"DK", "Europe/Copenhagen"},
                {"EE", "Europe/Tallinn"}, {"ES", "Europe/Madrid", "Africa/Ceuta", "Atlantic/Canary"},
                {"FI", "Europe/Helsinki"}, {"FO", "Atlantic/Faroe", "Atlantic/Faeroe"}, {"FR", "Europe/Paris"},
                {"GB", "Europe/London", "Europe/Belfast", "GB", "GB-Eire"}, {"GI", "Europe/Gibraltar"},
                {"GR", "Europe/Athens"}, {"HR", "Europe/Zagreb"}, {"HU", "Europe/Budapest"},
                {"IE", "Europe/Dublin", "Eire"}, {"IM", "Europe/Isle_of_Man"}, {"IS", "Atlantic/Reykjavik", "Iceland"},
                {"IT", "Europe/Rome"}, {"LI", "Europe/Vaduz"}, {"LT", "Europe/Vilnius"}, {"LU", "Europe/Luxembourg"},
                {"LV", "Europe/Riga"}, {"MC", "Europe/Monaco"}, {"MD", "Europe/Chisinau", "Europe/Tiraspol"},
                {"ME", "Europe/Podgorica"}, {"MK", "Europe/Skopje"}, {"MT", "Europe/Malta"},
                {"NL", "Europe/Amsterdam"}, {"NO", "Europe/Oslo", "Arctic/Longyearbyen", "Atlantic/Jan_Mayen"},
                {"PL", "Europe/Warsaw", "Poland"}, {"PT", "Europe/Lisbon", "Atlantic/Madeira", "Atlantic/Azores", "Portugal"},
                {"RO", "Europe/Bucharest"}, {"RS", "Europe/Belgrade"},
                {"RU", "Europe/Moscow", "W-SU", "Europe/Kaliningrad", "Europe/Samara", "Europe/Volgograd", "Europe/Saratov",
                        "Europe/Ulyanovsk", "Europe/Astrakhan", "Europe/Kirov", "Asia/Yekaterinburg", "Asia/Omsk",
                        "Asia/Novosibirsk", "Asia/Krasnoyarsk", "Asia/Irkutsk", "Asia/Vladivostok"},
                {"SE", "Europe/Stockholm"}, {"SI", "Europe/Ljubljana"}, {"SK", "Europe/Bratislava"},
                {"SM", "Europe/San_Marino"}, {"TR", "Europe/Istanbul", "Asia/Istanbul", "Turkey"},
                {"UA", "Europe/Kiev", "Europe/Kyiv", "Europe/Uzhgorod", "Europe/Zaporozhye"}, {"VA", "Europe/Vatican"},
                // 0.9.6: Australia e Sud America
                {"AU", "Australia/Sydney", "Australia/Melbourne", "Australia/Brisbane", "Australia/Adelaide", "Australia/Perth",
                        "Australia/Hobart", "Australia/Darwin", "Australia/Canberra", "Australia/ACT", "Australia/NSW",
                        "Australia/Victoria", "Australia/Queensland", "Australia/West", "Australia/South", "Australia/North",
                        "Australia/Tasmania", "Australia/Lord_Howe", "Australia/Broken_Hill", "Australia/Lindeman", "Australia/Eucla"},
                {"AR", "America/Argentina/Buenos_Aires", "America/Buenos_Aires", "America/Argentina/Cordoba", "America/Cordoba",
                        "America/Argentina/Mendoza", "America/Mendoza", "America/Argentina/Salta", "America/Argentina/Jujuy",
                        "America/Argentina/Tucuman", "America/Argentina/Catamarca", "America/Argentina/La_Rioja",
                        "America/Argentina/San_Juan", "America/Argentina/San_Luis", "America/Argentina/Rio_Gallegos",
                        "America/Argentina/Ushuaia"},
                {"BO", "America/La_Paz"},
                {"BR", "America/Sao_Paulo", "Brazil/East", "America/Rio_Branco", "America/Manaus", "America/Belem",
                        "America/Fortaleza", "America/Recife", "America/Bahia", "America/Cuiaba", "America/Campo_Grande",
                        "America/Porto_Velho", "America/Boa_Vista", "America/Araguaina", "America/Maceio", "America/Santarem",
                        "America/Noronha", "America/Eirunepe"},
                {"CL", "America/Santiago", "Chile/Continental", "America/Punta_Arenas", "Pacific/Easter"},
                {"CO", "America/Bogota"}, {"EC", "America/Guayaquil", "Pacific/Galapagos"}, {"GY", "America/Guyana"},
                {"PY", "America/Asuncion"}, {"PE", "America/Lima"}, {"SR", "America/Paramaribo"},
                {"UY", "America/Montevideo"}, {"VE", "America/Caracas"}};
        for (String[] r : tz) for (int i = 1; i < r.length; i++) TZ_COUNTRY.put(r[i], r[0]);
    }

    /** Paese RDS/DAB: chiave "ECC:cifra" (es. "E0:5" = Italia), per i paesi dei pacchetti. */
    private static final Map<String, String> RDS_COUNTRY = new HashMap<>();

    static {
        String[] m = {
                "E0:1=DE", "E0:3=AD", "E0:5=IT", "E0:6=BE", "E0:7=RU", "E0:9=AL", "E0:A=AT", "E0:B=HU", "E0:C=MT", "E0:D=DE",
                "E1:1=GR", "E1:2=CY", "E1:3=SM", "E1:4=CH", "E1:6=FI", "E1:7=LU", "E1:8=BG", "E1:9=DK", "E1:A=GI", "E1:C=GB",
                "E1:E=RO", "E1:F=FR",
                "E2:2=CZ", "E2:3=PL", "E2:4=VA", "E2:5=SK", "E2:9=LI", "E2:A=IS", "E2:B=MC", "E2:C=LT", "E2:D=RS", "E2:E=ES",
                "E2:F=NO",
                "E3:1=ME", "E3:2=IE", "E3:3=TR", "E3:4=MK", "E3:8=NL", "E3:9=LV", "E3:C=HR", "E3:E=SE", "E3:F=BY",
                "E4:1=MD", "E4:2=EE", "E4:6=UA", "E4:7=XK", "E4:8=PT", "E4:9=SI", "E4:F=BA"};
        for (String s : m) RDS_COUNTRY.put(s.substring(0, 4), s.substring(5));
    }

    /** Cifra del paese RDS di un paese (i territori usano quella del paese a cui appartengono le stazioni). */
    static char rdsDigit(String cc) {
        if ("AX".equals(cc)) cc = "FI";
        else if ("FO".equals(cc)) cc = "DK";
        else if ("IM".equals(cc)) cc = "GB";
        for (Map.Entry<String, String> e : RDS_COUNTRY.entrySet()) if (e.getValue().equals(cc)) return e.getKey().charAt(3);
        return 0;
    }

    /** Paesi dei pacchetti con quella cifra RDS. */
    static List<String> rdsCandidates(char digit) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : RDS_COUNTRY.entrySet())
            if (e.getKey().charAt(3) == digit && !out.contains(e.getValue())) out.add(e.getValue());
        java.util.Collections.sort(out);
        return out;
    }

    private static boolean known(String cc) {
        return cc != null && Arrays.asList(COUNTRIES).contains(cc);
    }

    /** Fonti del paese automatico, per la scelta e la diagnostica. */
    public static final class AutoInfo {
        public String tz = "", tzCountry, lang = "", langCountry, region = "", regionCountry;
        /** RDS: cifra più frequente (0 = nessun dato), paese esatto se c'è l'ECC, numero di servizi. */
        public char rdsDigit;
        public String rdsExact;
        public int rdsServices;
        public String country, reason, rdsNote = "";

        public String describe() {
            StringBuilder sb = new StringBuilder();
            sb.append("fuso ").append(tz.isEmpty() ? "?" : tz).append(" → ").append(tzCountry == null ? "—" : tzCountry);
            sb.append(" · lingua ").append(lang.isEmpty() ? "?" : lang).append(" → ").append(langCountry == null ? "—" : langCountry);
            sb.append(" · regione ").append(region.isEmpty() ? "?" : region).append(" → ").append(regionCountry == null ? "—" : regionCountry);
            sb.append(" · RDS ");
            if (rdsDigit == 0) sb.append("nessun dato");
            else {
                sb.append(rdsDigit).append(" (").append(rdsExact != null ? rdsExact : String.join("/", rdsCandidates(rdsDigit)))
                        .append(", ").append(rdsServices).append(" servizi DAB)");
            }
            sb.append(" ⇒ ").append(country).append(" (").append(reason).append(rdsNote.isEmpty() ? "" : ", " + rdsNote).append(')');
            return sb.toString();
        }
    }

    /** Dati RDS raccolti dalle stazioni DAB (identificativi distinti -> cifra/ECC). */
    private final Map<Long, String> rdsSeen = new HashMap<>();
    private volatile AutoInfo lastAuto;
    private volatile String lastAutoDiag = "";

    /** Paese automatico (compatibilità: senza dati RDS). */
    /**
     * 2.0.2 (punto 2): paese del tema «Festa del Paese» = paese dei loghi radio. {codice, fonte}: il primo paese scelto
     * a mano, oppure l'automatico con la lingua del launcher (fuso + lingua + regione + RDS). Mai la sola regione.
     */
    public static String[] festaCountry() {
        LogoPacks p = instance;
        String lang = com.mg4.launcher.L.locale().getLanguage();
        String choice = p != null ? p.choice() : AUTO;
        return new String[]{CountryRule.fromChoice(choice, autoCountry(lang)), CountryRule.source(choice)};
    }

    public static String autoCountry(String launcherLang) {
        LogoPacks p = instance;
        return p != null ? p.auto(launcherLang).country : resolve(launcherLang, (char) 0, null, 0).country;
    }

    private AutoInfo auto(String launcherLang) {
        char digit = 0;
        String exact = null;
        int services;
        synchronized (rdsSeen) {
            services = rdsSeen.size();
            if (services == 0) {
                // ultimo dato RDS sicuro delle accensioni precedenti
                String saved = sp.getString("rds_dato", "");
                if (saved.length() >= 1) {
                    digit = saved.charAt(0);
                    exact = saved.length() >= 4 ? saved.substring(2) : null;
                    services = sp.getInt("rds_servizi", 0);
                }
            } else {
                Map<Character, Integer> count = new HashMap<>();
                Map<Character, String> ex = new HashMap<>();
                for (String v : rdsSeen.values()) {
                    char d = v.charAt(0);
                    count.put(d, count.containsKey(d) ? count.get(d) + 1 : 1);
                    if (v.length() >= 4) ex.put(d, v.substring(2));
                }
                int best = 0;
                for (Map.Entry<Character, Integer> e : count.entrySet()) if (e.getValue() > best) {
                    best = e.getValue();
                    digit = e.getKey();
                }
                // dato sicuro: almeno 3 servizi e 3 su 4 con la stessa cifra
                if (best < 3 || best * 4 < services * 3) digit = 0;
                exact = digit == 0 ? null : ex.get(digit);
                if (digit != 0) {
                    String v = digit + (exact == null ? "" : ":" + exact);
                    if (!v.equals(sp.getString("rds_dato", "")) || sp.getInt("rds_servizi", 0) != services)
                        sp.edit().putString("rds_dato", v).putInt("rds_servizi", services).apply();
                }
            }
        }
        AutoInfo a = resolve(launcherLang, digit, exact, services);
        lastAuto = a;
        String d = a.describe();
        if (!d.equals(lastAutoDiag)) {
            lastAutoDiag = d;
            Diag.put("loghi.paeseAuto", d);
        }
        return a;
    }

    /** Scelta (1.0.0): RDS/DAB → lingua e regione d'accordo → fuso → regione da sola (→ lingua → IT). */
    static AutoInfo resolve(String launcherLang, char digit, String exact, int services) {
        AutoInfo a = new AutoInfo();
        try {
            java.util.TimeZone z = java.util.TimeZone.getDefault();
            a.tz = z == null ? "" : z.getID();
        } catch (Throwable ignored) {
        }
        a.tzCountry = TZ_COUNTRY.get(a.tz);
        String lang = launcherLang == null ? "" : launcherLang;
        if (lang.isEmpty() || lang.equals("auto")) lang = Locale.getDefault().getLanguage();
        a.lang = lang;
        a.langCountry = LANG_COUNTRY.get(lang);
        try {
            Locale sys;
            try {
                sys = android.content.res.Resources.getSystem().getConfiguration().getLocales().get(0);
            } catch (Throwable e) {
                sys = Locale.getDefault();
            }
            a.region = sys.toLanguageTag();
            String c = sys.getCountry() == null ? "" : sys.getCountry().toUpperCase(Locale.ROOT);
            a.regionCountry = known(c) ? c : null;
        } catch (Throwable ignored) {
        }
        a.rdsDigit = digit;
        a.rdsExact = exact;
        a.rdsServices = services;

        // 1.0.0: il fuso orario delle auto non è affidabile (auto italiane o spagnole con Europe/London o Europe/Paris).
        // Ordine: 1) RDS/DAB  2) lingua e regione d'accordo (es. it + IT)  3) fuso  4) regione da sola.
        // (La lingua da sola resta come ultima riserva prima del predefinito.)
        // L'inglese (en-GB) è la lingua di partenza del firmware anche fuori dal Regno Unito (Australia, Germania,
        // Francia nei log): "en + GB" non dice nulla sul paese e non conta come accordo.
        String agree = known(a.langCountry) && a.langCountry.equals(a.regionCountry) && !"en".equals(a.lang)
                ? a.langCountry : null;
        if (digit != 0) {
            List<String> cand = exact != null ? java.util.Collections.singletonList(exact) : rdsCandidates(digit);
            String pick = null;
            if (cand.size() == 1) pick = cand.get(0);
            else {
                // stessa cifra RDS per più paesi: decide l'altra fonte che RDS conferma, nello stesso ordine
                for (String s : new String[]{agree, a.tzCountry, a.regionCountry, a.langCountry})
                    if (s != null && cand.contains(s)) { pick = s; break; }
            }
            if (known(pick)) {
                a.country = pick;
                a.reason = "RDS";
                a.rdsNote = exact != null ? "ECC esatto" : cand.size() == 1 ? "cifra RDS" : "cifra RDS confermata da un'altra fonte";
                return a;
            }
            a.rdsNote = "RDS ambiguo (" + String.join("/", cand) + ")";
        }
        // 2.0.2: decisione in CountryRule (stesso ordine), condivisa con il tema «Festa del Paese»
        String[] d = CountryRule.decide(a.lang, known(a.langCountry) ? a.langCountry : null, a.regionCountry,
                known(a.tzCountry) ? a.tzCountry : null);
        a.country = d[0];
        a.reason = d[1];
        return a;
    }

    /**
     * Stazioni DAB trovate dalla radio: dall'identificativo del servizio si ricava il paese RDS
     * (4 bit alti dei 16 bit; con 32 bit c'è anche l'ECC). Le FM si scrivono solo nella diagnostica.
     */
    public static void noteStations(int band, List<MediaClient.Station> list) {
        LogoPacks p = instance;
        if (p == null || list == null || list.isEmpty()) return;
        if (band == MediaClient.BAND_FM) {
            StringBuilder sb = new StringBuilder();
            for (MediaClient.Station st : list) {
                if (st.sid <= 0) continue;
                if (sb.length() > 120) { sb.append('…'); break; }
                sb.append(sb.length() == 0 ? "" : " ").append(Long.toHexString(st.sid).toUpperCase(Locale.ROOT));
            }
            Diag.put("loghi.rdsFM", sb.length() == 0 ? "nessun codice" : sb.toString());
            return;
        }
        if (band != MediaClient.BAND_DAB) return;
        boolean changed = false;
        synchronized (p.rdsSeen) {
            for (MediaClient.Station st : list) {
                long sid = st.sid;
                if (sid <= 0 || p.rdsSeen.containsKey(sid)) continue;
                String v;
                if (sid > 0xFFFFL) {
                    // servizio a 32 bit: ECC (8 bit) + cifra del paese (4 bit) + numero
                    int ecc = (int) ((sid >> 24) & 0xFF);
                    char d = Character.toUpperCase(Character.forDigit((int) ((sid >> 20) & 0xF), 16));
                    String cc = RDS_COUNTRY.get(String.format(Locale.US, "%02X:%c", ecc, d));
                    v = d + (cc == null ? "" : ":" + cc);
                } else {
                    v = String.valueOf(Character.toUpperCase(Character.forDigit((int) ((sid >> 12) & 0xF), 16)));
                }
                if (v.charAt(0) == '0') continue;
                p.rdsSeen.put(sid, v);
                changed = true;
            }
        }
        if (changed) {
            String before = p.lastAuto == null ? "" : p.lastAuto.country;
            AutoInfo a = p.auto(com.mg4.launcher.L.locale().getLanguage());
            if (AUTO.equals(p.choice()) && !a.country.equals(before)) {
                Diag.put("loghi.paesi", AUTO + " → [" + a.country + "]");
                p.refresh(false);
            }
        }
    }

    public List<String> chosen() {
        String v = choice();
        List<String> out = new ArrayList<>();
        if (AUTO.equals(v)) {
            out.add(auto(com.mg4.launcher.L.locale().getLanguage()).country);
        } else {
            for (String s : v.split(",")) if (s.trim().length() == 2) out.add(s.trim().toUpperCase(Locale.ROOT));
        }
        return out;
    }

    public static String countryName(String cc) {
        String n = new Locale("", cc).getDisplayCountry(com.mg4.launcher.L.locale());
        return n == null || n.isEmpty() || n.equals(cc) ? cc : n;
    }

    // ---- stato -----------------------------------------------------------------------------

    public Map<String, Pack> installed() {
        return packs;
    }

    public String status() {
        return status;
    }

    public boolean isBusy() {
        return busy;
    }

    // ---- ricerca dei loghi -----------------------------------------------------------------

    /** 2.0.2 (aggiunta J): regola usata dall'ultima ricerca (esatto/alias, inizio parola, …), per verifica.loghi. */
    public static final class Match {
        public final File file;
        public final String rule;

        Match(File file, String rule) {
            this.file = file;
            this.rule = rule;
        }
    }

    /** Come find, con la regola che ha trovato il logo (o perché no). name = nome trasmesso com'è. */
    public Match match(String name, String norm) {
        if (norm == null || norm.isEmpty()) return new Match(null, "nome vuoto");
        Map<String, Pack> p = packs;
        List<String> order = new ArrayList<>(chosen());
        for (String cc : p.keySet()) if (!order.contains(cc)) order.add(cc);
        for (String cc : order) {
            Pack pk = p.get(cc);
            if (pk == null) continue;
            File f = pk.files.get(norm);
            if (f != null) return new Match(f, "esatto (" + cc + ")");
            f = LogoMatch.exact(norm, pk.files, pk.alias);
            if (f != null) return new Match(f, (pk.alias != null && pk.alias.containsKey(norm) ? "alias" : "esatto con o senza «radio»") + " (" + cc + ")");
        }
        // inizio parola: solo nei paesi scelti, un solo candidato in tutto (aggiunta J)
        File one = null;
        String oneKey = null;
        int n = 0;
        for (String cc : chosen()) {
            Pack pk = p.get(cc);
            if (pk == null) continue;
            for (String k : LogoMatch.prefixCandidates(name == null ? norm : name, norm, pk.files)) {
                File f = pk.files.get(k);
                if (one != null && f.getName().equals(one.getName())) continue;   // stesso logo in due paesi
                one = f;
                oneKey = cc + "/" + k;
                n++;
            }
        }
        if (n == 1) return new Match(one, "inizio parola (" + oneKey + ")");
        return new Match(null, n > 1 ? "inizio parola: " + n + " candidati, nessun logo" : "nessuno");
    }

    /** File del logo per il nome normalizzato (anche tramite alias), nei pacchetti dei paesi scelti per primi. */
    public File find(String norm) {
        return match(null, norm).file;
    }

    // ---- caricamento -----------------------------------------------------------------------

    private void loadAll() {
        Map<String, Pack> out = new HashMap<>();
        File[] dirs = root.listFiles();
        if (dirs != null) for (File d : dirs) {
            if (!d.isDirectory() || d.getName().length() != 2) continue;
            Pack p = load(d);
            if (p != null) out.put(p.cc, p);
        }
        packs = out;
        report();
        notifyChanged();
    }

    private Pack load(File d) {
        Pack p = new Pack();
        p.cc = d.getName();
        File[] fs = d.listFiles();
        if (fs == null) return null;
        long size = 0;
        for (File f : fs) {
            String n = f.getName();
            size += f.length();
            int dot = n.lastIndexOf('.');
            if (dot <= 0) continue;
            String ext = n.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (ext.equals("webp") || ext.equals("png") || ext.equals("jpg")) p.files.put(n.substring(0, dot), f);
        }
        File al = new File(d, "alias.txt");
        if (al.exists()) {
            try (InputStream in = new FileInputStream(al)) {
                for (String line : new String(readAll(in), "UTF-8").split("\n")) {
                    line = line.trim();
                    int eq = line.indexOf('=');
                    if (line.isEmpty() || line.startsWith("#") || eq <= 0) continue;
                    p.alias.put(StationLogos.norm(line.substring(0, eq)), StationLogos.norm(line.substring(eq + 1)));
                }
            } catch (Exception ignored) {
            }
        }
        if (p.files.isEmpty()) return null;
        p.logos = p.files.size();
        p.size = size;
        p.version = metaVer(p.cc);
        p.source = metaSrc(p.cc);
        return p;
    }

    /** 2.0.2 (punto 1e): pacchetti installati in breve («PT v2, GB v2»), per verifica.loghi. */
    public String installedShort() {
        StringBuilder sb = new StringBuilder();
        for (Pack p : packs.values()) sb.append(sb.length() == 0 ? "" : ", ").append(p.cc).append(" v").append(p.version);
        return sb.length() == 0 ? "nessuno" : sb.toString();
    }

    private void report() {
        StringBuilder sb = new StringBuilder();
        for (Pack p : packs.values()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(p.cc).append(" v").append(p.version).append(' ').append(p.logos).append(" loghi ")
                    .append(String.format(Locale.US, "%.1f MB", p.size / 1048576f))
                    .append(p.source.isEmpty() ? "" : " (" + p.source + ")");
        }
        Diag.put("loghi.paesi", choice() + " → " + chosen());
        AutoInfo a = auto(com.mg4.launcher.L.locale().getLanguage());
        if (!AUTO.equals(choice())) Diag.put("loghi.paeseAuto", a.describe() + " · non usato: paesi scelti a mano");
        Diag.put("loghi.pacchetti", sb.length() == 0 ? "nessuno" : sb.toString());
    }

    // ---- download --------------------------------------------------------------------------

    /** Controllo dei pacchetti: subito se manca un paese scelto, altrimenti al massimo una volta alla settimana. */
    public void refresh(boolean force) {
        // 2.0.2 (aggiunta J): «Aggiorna» a mano svuota anche la cache dei loghi (abbinamenti salvati e loghi presi online)
        Runnable r = onForceRefresh;
        if (force && r != null) r.run();
        bg.post(() -> check(force));
    }

    private volatile Runnable onForceRefresh;

    public void setOnForceRefresh(Runnable r) {
        onForceRefresh = r;
    }

    /** Da chiamare ogni tanto (es. ogni minuto): scarica quando la rete arriva. */
    public void tick() {
        bg.post(() -> {
            boolean missing = false;
            for (String cc : chosen()) if (!packs.containsKey(cc)) missing = true;
            long last = sp.getLong("controllo", 0);
            if ((missing || System.currentTimeMillis() - last > WEEK_MS) && System.currentTimeMillis() >= nextTry) check(false);
        });
    }

    private void check(boolean force) {
        if (busy) return;
        if (!online() || (!force && !Offline.canTry())) {
            setStatus("offline");
            return;
        }
        busy = true;
        notifyChanged();
        try {
            JSONObject idx = new JSONObject(new String(fetch(BASE_URL + "indice.json", 1_000_000), "UTF-8"));
            JSONArray arr = idx.getJSONArray("paesi");
            Map<String, JSONObject> byCc = new HashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                byCc.put(o.getString("codice"), o);
            }
            StringBuilder res = new StringBuilder();
            boolean waiting = false;
            for (String cc : chosen()) {
                JSONObject o = byCc.get(cc);
                if (o == null) {
                    res.append(cc).append(": nessun pacchetto; ");
                    continue;
                }
                Pack cur = packs.get(cc);
                String sha = o.optString("sha256", "");
                if (!force && cur != null && sha.equals(metaSha(cc))) {
                    res.append(cc).append(": aggiornato; ");
                    continue;
                }
                if (cur != null && sha.equals(metaSha(cc))) {
                    res.append(cc).append(": già all'ultima versione; ");
                    continue;
                }
                // 1.3.2: in Wi-Fi subito; con i dati dell'auto si chiede prima (col peso del pacchetto); lo
                // scaricamento interrotto riprende da dove era
                String key = "loghi " + cc;
                File part = new File(ctx.getCacheDir(), "loghi-" + cc + ".zip.part");
                long size = o.optLong("dimensione", -1);
                long left = size > 0 && part.isFile() ? Math.max(0, size - part.length()) : size;
                if (!NetGate.allowed(ctx, key, com.mg4.launcher.L.f(com.mg4.launcher.R.string.net_what_logos, countryName(cc)), left, false,
                        force, () -> refresh(true))) {
                    res.append(cc).append(": in attesa (").append(Diag.value("aggiornamenti.rete")).append("); ");
                    waiting = true;
                    continue;
                }
                byte[] zip;
                try {
                    if (size > 40_000_000) throw new IllegalStateException("troppo grande");
                    NetGate.fetchResume(BASE_URL + o.optString("file", cc + ".zip"), part, size, "MG4Launcher/1.0", 20000);
                    zip = readFile(part, 40_000_000);
                    //noinspection ResultOfMethodCallIgnored
                    part.delete();
                } finally {
                    NetGate.done(key);
                }
                String got = sha256(zip);
                if (!got.equalsIgnoreCase(sha)) {
                    res.append(cc).append(": hash diverso, scartato; ");
                    Diag.error("loghi.download", cc + " hash " + got + " invece di " + sha);
                    continue;
                }
                // 1.3.3: SHA-256 già verificato qui sopra; sostituzione e indice comune insieme
                int n = installWithMeta(cc, zip, sha, o.optInt("versione", 1), "internet");
                res.append(cc).append(": scaricato (").append(n).append(" loghi); ");
            }
            sp.edit().putLong("controllo", System.currentTimeMillis()).apply();
            Diag.put("loghi.download", res.toString().trim());
            migrate083();
            setStatus("ok");
            // 1.3.2: pacchetto in attesa del Wi-Fi o della scelta: niente indice riletto ogni minuto con i dati
            // (riparte da solo col Wi-Fi o dopo "Scarica ora"); un nuovo giro al massimo ogni 30 minuti
            nextTry = waiting ? System.currentTimeMillis() + 30 * 60_000L : 0;
            Offline.ok();
        } catch (Exception e) {
            nextTry = System.currentTimeMillis() + RETRY_MS;
            if (Offline.failed("pacchetti loghi", e)) {
                // 1.0.0: senza rete una riga sola (rete.offline), non un errore per tentativo
                nextTry = Math.max(System.currentTimeMillis() + Offline.waitMs(), System.currentTimeMillis() + 60_000L);
                setStatus("offline");
            } else {
                Diag.error("loghi.download", e.toString());
                setStatus("error");
            }
        } finally {
            busy = false;
            loadAll();
        }
    }

    /**
     * 0.8.3, una volta sola: chi era su "Automatico" aveva il pacchetto del paese sbagliato (regione del firmware, es. CH
     * per le auto italiane). Appena c'è quello giusto, si tolgono gli altri pacchetti scaricati in automatico.
     * Chi ha scelto i paesi a mano non viene toccato.
     */
    private void migrate083() {
        if (sp.getBoolean("migrazione083", false)) return;
        if (!AUTO.equals(choice())) {
            sp.edit().putBoolean("migrazione083", true).apply();
            return;
        }
        List<String> ch = chosen();
        for (String cc : ch) if (!new File(root, cc).isDirectory()) return;   // prima deve esserci quello giusto
        StringBuilder gone = new StringBuilder();
        for (String cc : new ArrayList<>(packs.keySet())) {
            if (ch.contains(cc) || !"internet".equals(metaSrc(cc))) continue;
            removePack(cc);
            gone.append(gone.length() == 0 ? "" : ", ").append(cc);
        }
        sp.edit().putBoolean("migrazione083", true).apply();
        Diag.put("loghi.migrazione", gone.length() == 0 ? "niente da cambiare (" + ch + ")" : "tolto " + gone + ", ora " + ch);
    }

    private void setStatus(String s) {
        status = s;
        notifyChanged();
    }

    /** Estrae lo zip in una cartella nuova e poi la sostituisce a quella vecchia (mai a metà). */
    private int install(String cc, byte[] zip) throws Exception {
        File tmp = new File(root, "." + cc + ".tmp-launcher");
        deleteTree(tmp);
        //noinspection ResultOfMethodCallIgnored
        tmp.mkdirs();
        int n = 0;
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            ZipEntry e;
            byte[] buf = new byte[16384];
            while ((e = z.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                String name = new File(e.getName()).getName();   // niente percorsi dentro lo zip
                String low = name.toLowerCase(Locale.ROOT);
                boolean img = low.endsWith(".webp") || low.endsWith(".png") || low.endsWith(".jpg");
                if (!img && !low.equals("alias.txt")) continue;
                try (FileOutputStream o = new FileOutputStream(new File(tmp, name))) {
                    int r;
                    long total = 0;
                    while ((r = z.read(buf)) > 0) {
                        total += r;
                        if (total > 2_000_000) throw new IllegalStateException("file troppo grande: " + name);
                        o.write(buf, 0, r);
                    }
                }
                if (img) n++;
            }
        }
        if (n == 0) {
            deleteTree(tmp);
            throw new IllegalStateException("nessun logo nello zip");
        }
        File dst = new File(root, cc);
        deleteTree(dst);
        if (!tmp.renameTo(dst)) throw new IllegalStateException("rinomina non riuscita");
        return n;
    }

    public void delete(String cc) {
        bg.post(() -> {
            removePack(cc);
            Diag.put("loghi.eliminato", cc);
            loadAll();
        });
    }

    // ---- chiavetta USB ---------------------------------------------------------------------

    /** Zip dei pacchetti trovati su memoria o chiavetta (MG4Launcher/loghi/CC.zip), non ancora proposti. */
    public List<File> usbPacksToOffer() {
        List<File> out = new ArrayList<>();
        List<File> dirs = new ArrayList<>();
        dirs.add(new File(Environment.getExternalStorageDirectory(), StationLogos.USER_FOLDER));
        File[] vols = new File("/storage").listFiles();
        if (vols != null) for (File v : vols) {
            if (v.getName().equals("emulated") || v.getName().equals("self")) continue;
            dirs.add(new File(v, StationLogos.USER_FOLDER));
        }
        for (File d : dirs) {
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                String n = f.getName();
                if (!n.toLowerCase(Locale.ROOT).endsWith(".zip") || n.length() != 6) continue;
                String id = f.getPath() + ":" + f.length() + ":" + f.lastModified();
                if (sp.getBoolean("usb_" + id, false)) continue;
                synchronized (offered) {
                    if (!offered.add(id)) continue;
                }
                out.add(f);
            }
        }
        return out;
    }

    /** Installa (o rifiuta, install = false) lo zip trovato su chiavetta; non verrà più proposto. */
    public void installUsb(File f, boolean install) {
        String id = f.getPath() + ":" + f.length() + ":" + f.lastModified();
        sp.edit().putBoolean("usb_" + id, true).apply();
        if (!install) return;
        bg.post(() -> {
            String cc = f.getName().substring(0, 2).toUpperCase(Locale.ROOT);
            try (InputStream in = new FileInputStream(f)) {
                byte[] zip = readAll(in);
                int n = installWithMeta(cc, zip, sha256(zip), sp.getInt("ver_" + cc, 0), "chiavetta");
                Diag.put("loghi.chiavetta", cc + ": installato (" + n + " loghi) da " + f.getPath());
            } catch (Exception e) {
                Diag.error("loghi.chiavetta", cc + ": " + e);
            }
            loadAll();
        });
    }

    // ---- utilità ---------------------------------------------------------------------------

    private boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            @SuppressWarnings("deprecation")
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable e) {
            return true;
        }
    }

    private static void deleteTree(File f) {
        if (!f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) deleteTree(x);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    static String sha256(byte[] b) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : d) sb.append(String.format(Locale.US, "%02x", x));
        return sb.toString();
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    /** 1.3.2: file scaricato con ripresa → byte (al massimo maxBytes). */
    private static byte[] readFile(File f, int maxBytes) throws Exception {
        if (f.length() > maxBytes) throw new IllegalStateException("troppo grande");
        try (InputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream((int) f.length());
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    private static byte[] fetch(String url, int maxBytes) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "MG4Launcher/1.0");
        c.setRequestProperty("Cache-Control", "no-cache");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new java.io.IOException("HTTP " + code + " " + url);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) throw new IllegalStateException("troppo grande");
                    bo.write(buf, 0, n);
                }
                return bo.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
