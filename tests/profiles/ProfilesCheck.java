package de.cm.ipscanner;

import java.util.Arrays;
import java.util.Collections;
import java.util.Objects;
import org.json.JSONArray;
import org.json.JSONObject;

/** Lokale Tests des Profil- und Dateiformats mit einer org.json-Laufzeit. */
public final class ProfilesCheck {
    private static final String NET = "192.168.178.0/24", GW = "192.168.178.1";
    private static final String A = "192.168.178.12", B = "192.168.178.101";
    private static final String ONE = "02:1A:23:34:45:56", TWO = "02:EE:DD:CC:BB:AA";
    private static final long NOW = 1798283200000L;
    private static int checks;

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual))
            throw new AssertionError("Erwartet „" + expected + "“, erhalten „" + actual + "“");
        checks++;
    }

    private static void invalid(Runnable job) {
        try {
            job.run();
            throw new AssertionError("Ungültige Eingabe akzeptiert");
        } catch (IllegalArgumentException expected) { checks++; }
    }

    private static void rejected(String json) { invalid(() -> Profiles.parse(json)); }

    private static void profiles() {
        Profiles p = new Profiles();
        equal(0, Profiles.parse(p.encode()).count());
        Profiles.Profile home = p.current(NET, GW);
        equal("Standard", home.name);
        equal(home, p.current(NET, GW));
        p.rename(home, "  Zuhause ");
        invalid(() -> p.create(NET, GW, "zuhause"));
        invalid(() -> p.create(NET, GW, "\t  "));
        invalid(() -> p.create(NET, GW, String.join("",Collections.nCopies(41,"X"))));
        invalid(() -> p.select(NET, GW, "Modellbau"));
        equal("Zuhause", p.current(NET,GW).name);
        home.edit(A, "Werkstatt", true, "/start", "", "cm", "Büro", "📂 Fach 2");
        Profiles.Profile office = p.create(NET,GW,"Büro");
        equal(null, office.get(A));
        equal(office, p.current(NET,GW));
        invalid(() -> p.rename(office, "Zuhause"));
        equal(Arrays.asList("Zuhause","Büro"),p.names(NET,GW));
        equal("Standard",p.current(NET,"").name);
        equal("Standard",p.current(NET,"192.168.178.2").name);
        equal(4,p.count());
        equal(1,p.deviceCount());
        Profiles backup = Profiles.parse(p.encode());
        equal("Büro",backup.current(NET,GW).name);
        equal("Werkstatt",backup.select(NET,GW,"Zuhause").get(A).alias);
        equal("Zuhause",Profiles.parse(backup.encode()).current(NET,GW).name);
        equal("Büro",p.current(NET,GW).name);
        p.remove(office);
        equal(home,p.current(NET,GW));
        invalid(() -> p.remove(office));
        invalid(() -> office.edit(A,"nein",false,"","","","",""));
        p.remove(home);
        equal(0,p.deviceCount());
        equal("Standard",p.current(NET,GW).name);
    }

    private static void subnet() {
        Profiles p = new Profiles();
        Profiles.Profile range = p.current("192.168.178.0/23",GW);
        for (String ip : new String[]{"192.168.178.1","192.168.178.255","192.168.179.0","192.168.179.254"})
            equal(ip,range.edit(ip,ip,false,"","","","","").ip);
        for (String ip : new String[]{"192.168.178.0","192.168.179.255","192.168.180.0","127.0.0.1",
                "10.0.0.1","192.168.178.01","19.2","::1","router.local",""})
            invalid(() -> range.edit(ip,ip,false,"","","","",""));
        Profiles.Profile point = p.current("10.2.3.8/31","");
        point.edit("10.2.3.8","A",false,"","","","","");
        point.edit("10.2.3.9","B",false,"","","","","");
        invalid(() -> point.edit("10.2.3.10","C",false,"","","","",""));
        for (String network : new String[]{"192.168.178.1/24","8.8.8.0/24","10.0.0.0/33","::/0",
                "192.168.178.0/024","192.168.178.0/-1","224.0.0.0/4","10.0.0.0/0",""})
            invalid(() -> p.current(network,GW));
        invalid(() -> p.current(NET,"router.local"));
        equal(6,Profiles.parse(p.encode()).deviceCount());
    }

    private static void history() {
        Profiles p = new Profiles();
        Profiles.Profile net = p.current(NET,GW);
        Profiles.Entry u = net.edit(A,"CM Radio",true,"/start","/mesh","cm","Büro","Abstellraum");
        equal(0L,u.first);
        equal(0L,u.last);
        equal(true,u.saved());
        equal("http://"+A+"/start",u.manual);
        equal("http://"+A+"/mesh",u.customMesh);
        equal(null,net.edit(A,"",false,"","","","",""));
        equal(null,net.get(A));
        equal(0,p.deviceCount());
        invalid(() -> net.seen(A,0,"","","","",""));
        net.seen(A,NOW,"radio","","","","");
        net.seen(A,NOW+100,"","Web","ESP32","CM","");
        net.seen(A,NOW-100,"","","","","");
        Profiles.Entry recorded = net.get(A);
        equal(NOW-100,recorded.first);
        equal(NOW+100,recorded.last);
        equal("radio",recorded.host);
        equal("Web",recorded.service);
        equal("ESP32",recorded.model);
        equal("CM",recorded.manufacturer);
        equal(false,recorded.saved());
        net.edit(A,"  Büro  Nord ",true,"https://"+A+":443/","", "cm", "Zimmer 1","📻");
        equal(NOW-100,net.get(A).first);
        equal("Büro Nord",net.get(A).alias);
        equal("https://"+A+"/",net.get(A).manual);
        equal(true,net.get(A).favorite);
        equal("📻",Profiles.parse(p.encode()).current(NET,GW).get(A).note);
        String old = p.encode();
        for (String address : new String[]{"http://"+B+"/","javascript:demo","https://alice@"+A+"/",
                "/?sid=123", "/?a=b&password=123", "/#tab?access_token=t", "/?%73id=123","//bad"})
            invalid(() -> net.edit(A,"Neu",false,address,"","","",""));
        invalid(() -> net.edit(A,"Neu",false,"","https://"+B,"","",""));
        invalid(() -> net.edit(A,"Neu",false,"","","evil:<tag>","",""));
        equal(old,p.encode());
        net.seen(B,NOW,"pc","","","","");
        net.clearHistory();
        equal(null,net.get(B));
        equal(0L,net.get(A).first);
        equal("",net.get(A).model);
        equal("Büro Nord",net.get(A).alias);
        equal("Zimmer 1",net.get(A).group);
        equal(1,p.deviceCount());
        net.remove(A);
        equal(0,p.deviceCount());
    }

    private static void move() {
        Profiles p = new Profiles();
        Profiles.Profile net = p.current(NET,GW);
        net.seen(A,NOW,"r1","","ESP32","CM","02-1a-23-34-45-56");
        equal(ONE,net.get(A).mac);
        net.edit(A,"Radio",true,"https://"+A+":8443/x?last="+A,"/mesh","cm","Hobby","Fach 2");
        net.seen(B,NOW+1,"r2","","","","02:ee:dd:cc:bb:aa");
        net.edit(B,"Kopierer",false,"/ui","","hp","Büro","Fach 3");
        net.seen(B,NOW+2,"","","","",ONE);
        equal(null,net.get(A));
        equal(ONE,net.get(B).mac);
        equal("Radio",net.get(B).alias);
        equal("https://"+B+":8443/x?last="+A,net.get(B).manual);
        equal("http://"+B+"/mesh",net.get(B).customMesh);
        equal("ESP32",net.get(B).model);
        equal(NOW,net.get(B).first);
        equal(1,net.entries().size());
        equal(2,p.deviceCount());
        Profiles imported = Profiles.parse(p.encode());
        Profiles.Profile swap = imported.current(NET,GW);
        swap.seen(A,NOW+3,"","","","",TWO);
        equal("Kopierer",swap.get(A).alias);
        equal("http://"+A+"/ui",swap.get(A).manual);
        equal("hp",swap.get(A).brand);
        equal(NOW+1,swap.get(A).first);
        equal(NOW+3,swap.get(A).last);
        equal("Radio",swap.get(B).alias);
        equal(2,swap.entries().size());
        equal(2,imported.deviceCount());
        swap.seen(A,NOW+4,"neues Gerät","","","","08:11:33:44:55:66");
        equal("",swap.get(A).alias);
        equal("",swap.get(A).note);
        equal("",swap.get(A).manual);
        equal(NOW+4,swap.get(A).first);
        equal(3,imported.deviceCount());
        swap.clearHistory();
        equal(1,imported.deviceCount());
        equal(null,swap.get(A));
        equal("",swap.get(B).mac);
        equal("Radio",swap.get(B).alias);
        for (String mac : new String[]{"FF:FF:FF:FF:FF:FF","00:00:00:00:00:00","x","01:22:33:44:55:66"})
            equal("",swap.seen(A,NOW,"","","","",mac).mac);
    }

    private static JSONObject first(JSONObject root) {
        return root.getJSONArray("profiles").getJSONObject(0);
    }
    private static JSONObject item(JSONObject root) {
        return first(root).getJSONArray("devices").getJSONObject(0);
    }

    private static void files() {
        Profiles p = new Profiles();
        p.settings.put("logos",false).put("web",true).put("autoUpdates",false);
        Profiles.Profile profile = p.current(NET,GW);
        profile.seen(A,NOW,"drucker","Büro","Tintenstrahl","HP",ONE);
        profile.edit(A,"Drucker \"1\" · 🔧",true,"/ui?test=1","","hp","","Decke \\ Nord");
        String raw = p.encode();
        Profiles loaded = Profiles.parse(new JSONObject(raw).toString(2));
        equal(false,loaded.settings.getBoolean("logos"));
        equal("Drucker \"1\" · 🔧",loaded.current(NET,GW).get(A).alias);
        equal("Decke \\ Nord",loaded.current(NET,GW).get(A).note);
        equal(1,loaded.count());
        for (String bad : new String[]{"", "null", "[]","{}", "{", "'x'", raw+"x", raw+"{}",
                raw.replaceFirst("\\{","{\\\"extra\\\":true,"),raw.replace("\"version\":1","\"version\":1.0"),
                raw.replace("\"version\":1","\"version\":01"), raw.replace("\"version\":1","\"version\":1e0"),
                raw.replace("\"version\":1","\"version\":1,\"version\":1"),
                raw.replace("\"version\":1","\"version\":1,\"v\\u0065rsion\":1"),
                raw.replace("\"format\"","format"),raw.replace("\"format\"","'format'"),
                raw.replace("\"logos\":false","\"logos\":\"false\""),
                "/*test*/"+raw,raw.substring(0,raw.length()-1)+",}",
                raw.replace("Büro","Bü\\u0000ro"), raw.replace("Büro","Bü\\udfffro"),
                raw.replace("Büro","Bü\\qro"), String.join("",Collections.nCopies(5000,"[")),
                new String(new char[Profiles.MAX_BYTES+1])})
            rejected(bad);
        JSONObject root = new JSONObject(raw);
        root.getJSONObject("settings").put("password","no");
        rejected(root.toString());
        rejected(new JSONObject(raw).put("version",2).toString());
        rejected(new JSONObject(raw).put("profiles",new JSONArray().put(new JSONObject())).toString());
        for (Object[] change : new Object[][]{{"extra","x"},{"ip",GW},{"host","x\nz"},{"first",-1L},
                {"first",NOW+1},{"first",0},{"last","123"},{"parked",1},{"favorite","true"},
                {"customMesh","https://"+B+"/"},{"brand","x/y"},{"manual","/test"},
                {"note",String.join("",Collections.nCopies(501,"x"))},{"mac","00:00:00:00:00:00"}}) {
            root = new JSONObject(raw);
            item(root).put((String)change[0],change[1]);
            rejected(root.toString());
        }
        root = new JSONObject(raw);
        first(root).put("active",false);
        rejected(root.toString());
        root = new JSONObject(raw);
        root.getJSONArray("profiles").put(first(root));
        rejected(root.toString());
        root = new JSONObject(raw);
        first(root).getJSONArray("devices").put(item(root));
        rejected(root.toString());
        equal(raw,p.encode());
        p.settings.put("sid",true);
        invalid(p::encode);
    }

    private static void limits() {
        Profiles p = new Profiles();
        for (int i=0;i<64;i++) p.create(NET,GW,"Profil "+i);
        invalid(() -> p.create(NET,GW,"Weitere"));
        equal(64,Profiles.parse(p.encode()).count());
        Profiles many = new Profiles();
        Profiles.Profile area = many.current("10.0.0.0/8","10.0.0.1");
        for (int i=0;i<Profiles.MAX_DEVICES;i++)
            area.seen("10.2."+(i/256)+"."+(i%256),NOW,"PC","","","","");
        equal(Profiles.MAX_DEVICES,many.deviceCount());
        invalid(() -> area.seen("10.1.1.1",NOW,"PC","","","",""));
        equal(Profiles.MAX_DEVICES,Profiles.parse(many.encode()).deviceCount());
        area.clearHistory();
        equal(0,many.deviceCount());
    }

    public static void main(String[] args) {
        profiles();
        subnet();
        history();
        move();
        files();
        limits();
        System.out.println("ProfilesCheck OK ("+checks+" Prüfungen)");
    }
}
