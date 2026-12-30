package tv.sofa.app.core;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class CoreTest {
    static final String LIST = "\uFEFF#EXTM3U\n"
            + "#EXTINF:-1 tvg-id=\"la1.es\" tvg-logo=\"http://l/1.png\" group-title=\"Generalistas\",ES: La 1 HD\nhttp://s/live/u/p/1.ts\n"
            + "#EXTINF:-1 group-title=\"Cine, estreno\",Uno, dos y tres\nhttp://s/movie/u/p/2.mkv\n"
            + "#EXTINF:-1 group-title=\"Drama\",Faro Norte S01 E01\nhttp://s/series/u/p/3.mkv\n"
            + "#EXTINF:-1 group-title=\"Drama\",Faro Norte S01 E02\nhttp://s/series/u/p/4.mkv\n"
            + "#EXTINF:-1 group-title=\"Deportes\",DAZN LaLiga\nhttp://s/live/u/p/7.ts\n"
            + "#EXTINF:-1 group-title=\"Documentales\",Movistar Deportes\nhttp://s/live/u/p/8.ts\n"
            + "#EXTINF:-1 group-title=\"XXX +18\",Canal Noche\nhttp://s/live/u/p/5.ts\n"
            + "#EXTINF:-1,Sin grupo\n#EXTGRP:Otros\nhttp://s/6.m3u8\n";
    static final Map<String, Boolean> NONE = Collections.emptyMap();

    static Catalog cat(String m3u, Map<String, Boolean> o) throws Exception { return new Catalog(M3uParser.parse(new StringReader(m3u)), o); }

    @Test public void sortsByContent() throws Exception {
        Catalog c = cat(LIST, NONE);
        assertEquals(8, c.raw.size());
        assertEquals("[Generalistas, Otros]", c.part(Catalog.Part.LIVE).keySet().toString());
        assertEquals("Uno, dos y tres", c.part(Catalog.Part.MOVIES).get("Cine, estreno").get(0).name);
        List<Item> drama = c.part(Catalog.Part.SERIES).get("Drama");
        assertEquals(1, drama.size());
        assertEquals("Faro Norte", drama.get(0).name);
        assertEquals(2, drama.get(0).episodes.size());
        assertEquals("[XXX +18]", c.part(Catalog.Part.ADULT).keySet().toString());
    }

    @Test public void sportsIsItsOwnSection() throws Exception {
        Catalog c = cat(LIST, NONE);
        // «DAZN LaLiga» (categoria Deportes) y «Movistar Deportes» (por nombre) van a Deportes, no a TV directo
        java.util.List<String> sport = new java.util.ArrayList<>();
        for (java.util.List<Item> l : c.part(Catalog.Part.SPORTS).values()) for (Item i : l) sport.add(i.name);
        assertTrue(sport.contains("DAZN LaLiga"));
        assertTrue(sport.contains("Movistar Deportes"));
        assertFalse(c.part(Catalog.Part.LIVE).containsKey("Deportes"));
        assertEquals(1, c.search("dazn", 10).size());   // deportes si sale en el buscador
        assertTrue(SportsFilter.matches("ES | Movistar LaLiga TV"));
        assertFalse(SportsFilter.matches("Cine Accion"));
    }

    @Test public void adultIsHiddenFromSearchAndCanBeChangedByHand() throws Exception {
        assertTrue(cat(LIST, NONE).search("noche", 10).isEmpty());
        assertEquals(1, cat(LIST, NONE).search("tres UNO", 10).size());
        Map<String, Boolean> o = new HashMap<>();
        o.put("XXX +18", false);
        o.put("Otros", true);
        Catalog c = cat(LIST, o);
        assertEquals("[Otros]", c.part(Catalog.Part.ADULT).keySet().toString());
        assertEquals(1, c.search("noche", 10).size());
    }

    @Test public void adultNames() {
        for (String s : new String[]{"XXX", "Adultos", "For Adults", "+18", "ES | ADULT", "Erótico"}) assertTrue(s, AdultFilter.group(s));
        for (String s : new String[]{"Adult Swim", "Deportes", "Infantil", "Canal 18", "Cine 2018"}) assertFalse(s, AdultFilter.group(s));
        assertFalse(AdultFilter.name("xXx: Reactivated"));
    }

    @Test public void matchesChannelsAcrossLists() throws Exception {
        Catalog other = cat("#EXTM3U\n#EXTINF:-1 group-title=\"TDT\",La 1 FHD\nhttp://o/1\n"
                + "#EXTINF:-1 group-title=\"TDT\",La 2 FHD\nhttp://o/2\n#EXTINF:-1 tvg-id=\"A3.es\" group-title=\"TDT\",A3\nhttp://o/3\n", NONE);
        assertEquals("http://o/1", other.find("ES: La 1 HD", "", Item.Kind.LIVE).url);
        assertEquals("http://o/2", other.find("la 2", "", Item.Kind.LIVE).url);
        assertEquals("http://o/3", other.find("Antena 3", "a3.es", Item.Kind.LIVE).url);
        assertNull(other.find("La 3", "", Item.Kind.LIVE));
        assertNull(other.find("La 1", "", Item.Kind.MOVIE));
        assertNotEquals(Text.key("Canal+"), Text.key("Canal"));
        assertEquals("4k", Text.key("4K"));
    }

    @Test public void favoritesSurviveSaving() throws Exception {
        Catalog c = cat(LIST, NONE);
        Favorites f = new Favorites();
        Item la1 = c.part(Catalog.Part.LIVE).get("Generalistas").get(0);
        f.add(f.folder("Diario"), la1);
        f.add(f.folder("diario "), la1);
        f.folder("Deportes");
        Favorites.move(f.folders, f.folders.get(1), -1);
        Favorites g = Favorites.fromJson(f.toJson());
        assertEquals("Deportes", g.folders.get(0).name);
        assertEquals(1, g.folders.get(1).favs.size());
        assertEquals("la1.es", g.folders.get(1).favs.get(0).tvgId);
        assertTrue(Favorites.fromJson("roto").folders.isEmpty());
    }

    @Test public void pin() {
        String h = Pin.hash("0420");
        assertTrue(Pin.check("0420", h));
        assertFalse(Pin.check("0421", h));
        assertFalse(h.contains("0420"));
        assertNotEquals(h, Pin.hash("0420"));
    }

    @Test public void slots() {
        assertEquals(Slot.VPN, Slot.choose(Slot.Mode.AUTO, true, true, true));
        assertEquals(Slot.NORMAL, Slot.choose(Slot.Mode.AUTO, false, true, true));
        assertEquals(Slot.NORMAL, Slot.choose(Slot.Mode.AUTO, true, true, false));
        assertNull(Slot.choose(Slot.Mode.AUTO, false, false, true));
        assertFalse(Slot.mayUse(Slot.VPN, Slot.Mode.AUTO, false));
        assertTrue(Slot.mayUse(Slot.VPN, Slot.Mode.VPN, false));
    }

    static final String CONF = "[Interface]\r\nAddress = 10.14.0.2/16\r\nPrivateKey = " + "A".repeat(43) + "=\r\nDNS = 162.252.172.57\r\n\r\n"
            + "[Peer]\r\nPublicKey = " + "B".repeat(43) + "=\r\nAllowedIPs = 0.0.0.0/0\r\nEndpoint = es-mad.prod.surfshark.com:51820\r\n";

    @Test public void wireguard() {
        assertNull(WgConf.problem(CONF));
        assertNotNull(WgConf.problem(CONF.replaceAll("PrivateKey = \\S+", "PrivateKey = <insert_your_private_key_here>")));
        assertNotNull(WgConf.problem("hola"));
        String c = WgConf.onlyFor(CONF.replace("DNS", "ExcludedApplications = x\r\nDNS"), "tv.sofa.app");
        assertTrue(c.startsWith("[Interface]\nIncludedApplications = tv.sofa.app\n"));
        assertFalse(c.contains("Excluded"));
        assertEquals("España · MAD", WgConf.label("es-mad.prod.surfshark.com.conf"));
        assertEquals("Reino Unido · LON", WgConf.label("uk-lon.prod.surfshark.com.conf"));
        assertEquals("casa", WgConf.label("casa.conf"));
    }

    @Test public void template() {
        String pro = "https://pro.ffibo.xyz/get.php?username={USER}&password={PASS}&type=m3u_plus&output=ts";
        String apps = "https://apps.ffibo.xyz/get.php?username={USER}&password={PASS}&type=m3u_plus&output=ts";
        // Las mismas credenciales valen para las dos listas, solo cambia el servidor
        assertEquals("https://pro.ffibo.xyz/get.php?username=u+1&password=p%2Fa&type=m3u_plus&output=ts",
                ListUrl.fromTemplate(pro, "u 1", "p/a"));
        assertTrue(ListUrl.fromTemplate(apps, "u 1", "p/a").startsWith("https://apps.ffibo.xyz/"));
        assertEquals("", ListUrl.fromTemplate(pro, "", "x"));   // sin usuario, no hay lista
        assertEquals("", ListUrl.fromTemplate(pro, "u", ""));   // sin contraseña, no hay lista
        assertEquals("http://directo/lista.m3u", ListUrl.fromTemplate("http://directo/lista.m3u", "", ""));
    }

    @Test public void login() {
        assertEquals("http://s:8080/get.php?username=a&password=b%26c&type=m3u_plus&output=ts", ListUrl.fromLogin("s:8080/", "a", "b&c"));
    }

    @Test public void xtream() {
        assertEquals("12345", Xtream.streamId("http://s:8080/movie/u/p/12345.mkv"));
        assertEquals("678", Xtream.streamId("http://s/series/u/p/678.mp4?x=1"));
        assertTrue(Xtream.isXtream("http://s/movie/u/p/1.mkv"));
        assertFalse(Xtream.isXtream("http://s/live/u/p/1.ts"));
        assertEquals("http://s:8080/player_api.php?username=u&password=p%2F1&action=get_vod_info&vod_id=12345",
                Xtream.api("http://s:8080/movie/u/p%2F1/12345.mkv", "u", "p/1", "get_vod_info", "vod_id", "12345"));

        Xtream.Info vod = Xtream.parseVodInfo("{\"info\":{\"plot\":\"Trama\",\"cast\":\"Actriz\",\"rating\":\"7.8\",\"movie_image\":\"http://img/p.jpg\",\"genre\":\"Acción\"}}");
        assertEquals("Trama", vod.plot);
        assertEquals("7.8", vod.rating);
        assertEquals("http://img/p.jpg", vod.poster);

        java.util.List<Xtream.Episode> eps = new java.util.ArrayList<>();
        Xtream.Info se = Xtream.parseSeriesInfo("{\"info\":{\"plot\":\"Serie\",\"cover\":\"http://c.jpg\"},\"episodes\":{\"1\":[{\"id\":\"9001\",\"title\":\"Piloto\",\"episode_num\":1}]}}", eps);
        assertEquals("Serie", se.plot);
        assertEquals(1, eps.size());
        assertEquals("9001", eps.get(0).id);
        assertEquals("http://s/series/u/p/9001.mkv", Xtream.seriesEpisodeUrl("http://s/series/u/p/1.mkv", "u", "p", "9001", ""));
        assertEquals("", Xtream.parseVodInfo("basura").plot);
    }

    @Test public void genres() {
        assertEquals("Terror", Genres.of("ES - PELÍCULAS TERROR"));
        assertEquals("Documental", Genres.of("ES - DOCUMENTALES"));
        assertEquals("Suspense", Genres.of("ES - THRILLER"));
        assertEquals("Psicológico", Genres.of("ES - PSICOLÓGICO"));
        assertEquals("Otras", Genres.of("ES - PELÍCULAS 2026"));   // el año ya no sale de la categoría

        java.util.LinkedHashMap<String, java.util.List<Item>> cat = new java.util.LinkedHashMap<>();
        cat.put("ES - PELÍCULAS TERROR", java.util.Arrays.asList(movieY("a", 2020), movieY("b", 2026)));
        cat.put("ES - COMEDIA ESPAÑOLA", java.util.Arrays.asList(movieY("c", 2026)));
        java.util.Map<String, java.util.List<Item>> g = Genres.byGenre(cat);
        // Españolas antes que géneros; SIN carpetas de año
        assertEquals("[Españolas, Terror, Comedia]", g.keySet().toString());
        assertEquals(1, g.get("Españolas").size());   // la comedia española
        assertEquals(2, g.get("Terror").size());

        // Filtro por año (del título)
        assertEquals(1, Genres.inYears(g.get("Terror"), 2026, 2026).size());  // solo b
        assertEquals(2, Genres.inYears(g.get("Terror"), 2000, 2030).size());  // a y b
        assertEquals(2, Genres.inYears(g.get("Terror"), 0, 0).size());        // sin filtro
        assertEquals("[2026, 2020]", Genres.yearsOf(g.values()).toString()); // años presentes, desc

        // El género puede venir ya dado (p.ej. de get_vod_info)
        assertEquals("Documental", Genres.bucketOf("Documental"));
        assertEquals("Ciencia ficción", Genres.bucketOf("Sci-Fi"));
    }

    @Test public void epg() {
        String t1 = java.util.Base64.getEncoder().encodeToString("Telediario".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String t2 = java.util.Base64.getEncoder().encodeToString("Película".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String json = "{\"epg_listings\":["
                + "{\"title\":\"" + t1 + "\",\"start_timestamp\":\"1000\",\"stop_timestamp\":\"2000\"},"
                + "{\"title\":\"" + t2 + "\",\"start_timestamp\":\"2000\",\"stop_timestamp\":\"3000\"}]}";
        java.util.List<Epg.Prog> ps = Epg.parseShort(json);
        assertEquals(2, ps.size());
        assertEquals("Telediario", ps.get(0).title);
        Epg.Prog now = Epg.nowAt(ps, 1500);
        assertEquals("Telediario", now.title);
        assertEquals(50, Epg.percent(now, 1500));
        assertEquals("Película", Epg.nextAt(ps, 1500).title);
        assertEquals("123", XtreamApi.streamId("http://h/live/u/p/123.ts"));
    }

    static Item movie(String id) { return new Item("Peli " + id, "", "cat", "http://s/movie/u/p/" + id + ".mkv", "", Item.Kind.MOVIE); }
    static Item movieY(String id, int year) { return new Item("Peli " + id + " (" + year + ")", "", "cat", "http://s/movie/u/p/" + id + ".mkv", "", Item.Kind.MOVIE); }

    @Test public void xtreamApi() {
        assertTrue(XtreamApi.looksXtream("https://pro.ffibo.xyz/get.php?username=a&password=b&type=m3u_plus"));
        assertFalse(XtreamApi.looksXtream("http://host/lista.m3u"));
        assertEquals("https://pro.ffibo.xyz", XtreamApi.base("https://pro.ffibo.xyz/get.php?username=a&password=b"));
        assertEquals("https://pro.ffibo.xyz/player_api.php?username=a+b&password=p%2Fq&action=get_live_streams",
                XtreamApi.action("https://pro.ffibo.xyz", "a b", "p/q", "get_live_streams"));

        java.util.Map<String,String> cats = XtreamApi.categories("[{\"category_id\":\"1\",\"category_name\":\"Deportes\"}]");
        assertEquals("Deportes", cats.get("1"));

        java.util.List<Item> live = XtreamApi.live(
                "[{\"stream_id\":\"501\",\"name\":\"DAZN 1\",\"category_id\":\"1\",\"stream_icon\":\"http://i/d.png\",\"epg_channel_id\":\"dazn1\"}]",
                cats, "https://pro.ffibo.xyz", "u", "p");
        assertEquals(1, live.size());
        assertEquals("https://pro.ffibo.xyz/live/u/p/501.ts", live.get(0).url);
        assertEquals("Deportes", live.get(0).group);
        assertEquals("dazn1", live.get(0).tvgId);

        java.util.List<Item> vod = XtreamApi.movies(
                "[{\"stream_id\":\"88\",\"name\":\"Peli\",\"category_id\":\"9\",\"container_extension\":\"mkv\"}]",
                cats, "https://pro.ffibo.xyz", "u", "p");
        assertEquals("https://pro.ffibo.xyz/movie/u/p/88.mkv", vod.get(0).url);
        assertEquals(Item.Kind.MOVIE, vod.get(0).kind);

        java.util.List<Item> se = XtreamApi.series("[{\"series_id\":\"7\",\"name\":\"Serie\",\"category_id\":\"1\",\"cover\":\"http://c.jpg\"}]", cats);
        assertEquals("series:7", se.get(0).url);
        assertNotNull(se.get(0).episodes);

        java.util.List<Item> eps = XtreamApi.episodes(
                "{\"episodes\":{\"1\":[{\"id\":\"9001\",\"title\":\"Piloto\",\"container_extension\":\"mp4\",\"episode_num\":1}]}}",
                "https://pro.ffibo.xyz", "u", "p");
        assertEquals(1, eps.size());
        assertEquals("https://pro.ffibo.xyz/series/u/p/9001.mp4", eps.get(0).url);
    }

    @Test public void phoneSetup() throws Exception {
        final JSONObject[] got = new JSONObject[1];
        SetupServer s = new SetupServer("<p>hola</p>", new SetupServer.Handler() {
            @Override public JSONObject state() throws Exception { return new JSONObject().put("normal", true); }
            @Override public void save(JSONObject d) { got[0] = d; if (d.has("mal")) throw new IllegalArgumentException("Está mal"); }
        });
        String base = "http://127.0.0.1" + s.path();
        assertEquals("<p>hola</p>", http(base, null));
        assertTrue(new JSONObject(http(base + "/state", null)).getBoolean("normal"));
        assertTrue(new JSONObject(http(base + "/save", "{\"n\":\"ñ\"}")).getBoolean("ok"));
        assertEquals("ñ", got[0].getString("n"));
        assertEquals("Está mal", new JSONObject(http(base + "/save", "{\"mal\":1}")).getString("error"));
        HttpURLConnection bad = (HttpURLConnection) new URL(base.substring(0, base.lastIndexOf('/')) + "/otro").openConnection();
        assertEquals(404, bad.getResponseCode());
        s.close();
    }

    static String http(String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        if (body != null) { c.setDoOutput(true); c.getOutputStream().write(body.getBytes("UTF-8")); }
        try (InputStream in = c.getInputStream(); Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A")) { return sc.hasNext() ? sc.next() : ""; }
    }
}
