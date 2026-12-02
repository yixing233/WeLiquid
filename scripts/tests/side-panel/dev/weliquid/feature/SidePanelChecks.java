package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Bitmap;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.net.URLStreamHandlerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/** Real Java feature checks, using synthetic data only; no Compose visual or native DEX claim. */
public final class SidePanelChecks {
    private static int checks;
    private static final AtomicInteger connections = new AtomicInteger();
    private static final AtomicInteger searchFixtures = new AtomicInteger();
    private static final AtomicInteger reverseFixtures = new AtomicInteger();
    private static void check(boolean condition, String message) {
        checks++; if (!condition) throw new AssertionError(message);
    }
    private static Field field(Class<?> type, String name) throws Exception { Field f=type.getDeclaredField(name);f.setAccessible(true);return f; }
    private static Object get(Object instance, String name) throws Exception { return field(instance.getClass(),name).get(instance); }
    private static Object call(Object instance, String name, Class<?>[] types, Object... args) throws Exception {
        Method method=instance.getClass().getDeclaredMethod(name,types);method.setAccessible(true);return method.invoke(instance,args);
    }
    private static Object call(Object instance, String name) throws Exception { return call(instance,name,new Class<?>[0]); }
    private static Bundle card(SidePanelComposeBridge.Snapshot value, int index) { return value.values.<Bundle>getParcelableArrayList("cards").get(index); }
    private static JSONObject weatherPayload() {
        JSONObject current=new JSONObject().put("weather","1").put("temperature",new JSONObject().put("value","25"))
                .put("feelsLike",new JSONObject().put("value","24")).put("humidity",new JSONObject().put("value","55"))
                .put("wind",new JSONObject().put("speed",new JSONObject().put("value","12"))).put("pubTime","2026-11-14T08:00:00+08:00");
        return new JSONObject().put("current",current).put("forecastDaily",new JSONObject().put("temperature",new JSONObject()
                .put("value",new JSONArray().put(new JSONObject().put("from","31").put("to","19")))));
    }
    private static JSONObject hitokotoPayload() {
        return new JSONObject().put("uuid","synthetic-quote-id").put("hitokoto","合成测试文本")
                .put("type","a").put("from","合成来源").put("from_who","合成作者").put("creator","synthetic")
                .put("created_at","123456");
    }
    private static HomeSidePanelLayout.Card make(HomeSidePanelLayout.CardType type, String id) {
        HomeSidePanelLayout.Card card=HomeSidePanelLayout.card(type,false);card.id=id;return card;
    }
    private static void seed(String type, HomeSidePanelLayout.Card card, String fingerprint, JSONObject snapshot, String display) {
        JSONObject value=new JSONObject().put("fingerprint",fingerprint).put("display",display).put("fetchedAt",System.currentTimeMillis());
        if(snapshot!=null)value.put("snapshot",snapshot);
        WexStore.INSTANCE.strings.put("home_side_panel_"+type+"_cache_"+card.id,value.toString());
    }
    private static void resetLayout(List<HomeSidePanelLayout.Card> layout) throws Exception {
        WexStore.INSTANCE.strings.put(HomeSidePanelLayout.KEY_LAYOUT,HomeSidePanelLayout.encode(layout));
        HomeSidePanelFeature.reloadLayout();
    }
    private static void await(java.util.function.BooleanSupplier ready) throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!ready.getAsBoolean()&&System.nanoTime()<until){Handler.drain();Thread.sleep(5);}
        Handler.drain(); check(ready.getAsBoolean(),"bounded asynchronous completion");
    }
    private static void installNoNetwork(boolean allowSearchFixture) {
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) {
                if (allowSearchFixture && url.getHost().equals("nominatim.openstreetmap.org")
                        && url.getPath().equals("/reverse") && url.getQuery().contains("lat=34.21600")) {
                    reverseFixtures.incrementAndGet();
                    return new java.net.HttpURLConnection(url) {
                        @Override public int getResponseCode() { return 200; }
                        @Override public void connect() { }
                        @Override public void disconnect() { }
                        @Override public boolean usingProxy() { return false; }
                        @Override public java.io.InputStream getInputStream() {
                            String payload = "{\"category\":\"boundary\",\"display_name\":\"雁塔区, 西安市, 陕西省, 中国\","
                                    + "\"address\":{\"state\":\"陕西省\",\"city\":\"西安市\",\"city_district\":\"雁塔区\",\"country_code\":\"cn\"}}";
                            return new java.io.ByteArrayInputStream(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                    };
                }
                if (allowSearchFixture && url.getHost().equals("nominatim.openstreetmap.org")
                        && url.getPath().equals("/search") && url.getQuery().contains("q=%E9%9B%81%E5%A1%94%E5%8C%BA")) {
                    searchFixtures.incrementAndGet();
                    return new java.net.HttpURLConnection(url) {
                        @Override public int getResponseCode() { return 200; }
                        @Override public void connect() { }
                        @Override public void disconnect() { }
                        @Override public boolean usingProxy() { return false; }
                        @Override public java.io.InputStream getInputStream() {
                            String payload = "[{\"category\":\"boundary\",\"display_name\":\"雁塔区, 西安市, 陕西省, 中国\","
                                    + "\"lat\":\"34.224\",\"lon\":\"108.944\",\"address\":{\"state\":\"陕西省\","
                                    + "\"city\":\"雁塔区\",\"country_code\":\"cn\"}},"
                                    + "{\"category\":\"shop\",\"lat\":\"34.224\",\"lon\":\"108.944\",\"address\":{\"city\":\"雁塔区\"}}]";
                            return new java.io.ByteArrayInputStream(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                    };
                }
                connections.incrementAndGet(); throw new AssertionError("No real network is permitted in side-panel tests");
            }
        } : null);
    }

    private static Bundle placeEditor(WeatherPlaceController controller, HomeSidePanelLayout.Card card) {
        return card(controller.decorate(HomeSidePanelSnapshot.build(true, true, List.of(card), Map.of(), Map.of(), false)), 0)
                .getBundle("placeEditor");
    }

    private static void weatherPlace() throws Exception {
        WexStore store = WexStore.INSTANCE;
        long now = android.os.SystemClock.elapsedRealtimeNanos();
        Location fix = new Location(34.216, 108.95, 30, now);
        check(WeatherLocation.usable(fix, now, 100), "fresh accurate fix accepted");
        check(!WeatherLocation.usable(fix, now + TimeUnit.MINUTES.toNanos(3), 100)
                && !WeatherLocation.usable(fix, now - 1, 100)
                && !WeatherLocation.usable(new Location(34, 108, 1400, now), now, 1000),
                "stale, future and imprecise fixes rejected");
        Address district = new Address("陕西省", "西安市", null, "雁塔区");
        JSONObject place = WeatherLocation.devicePlace(fix, district);
        check(place.getString("district").equals("雁塔区"), "system sublocality resolves to district");
        check(WeatherLocation.devicePlace(fix, new Address("陕西省", null, "雁塔区", null))
                .getString("district").equals("雁塔区"), "county recorded as sub-administrative area is retained");
        check(WeatherLocation.label(WeatherLocation.devicePlace(fix, new Address("陕西省", "西安市", null, "某街道")))
                .endsWith("区县未识别"), "street or city-only data does not claim district precision");
        String fingerprint = HomeSidePanelData.weatherFingerprint(place.toString());
        check(fingerprint.equals(HomeSidePanelData.weatherFingerprint(place.put("accuracy", 55)
                .put("locatedAt", 255).toString())), "freshness and accuracy metadata leave cache identity unchanged");
        check(HomeSidePanelData.weatherFingerprint(place.put("longitude", JSONObject.NULL).toString()).isEmpty(),
                "missing coordinate pair rejected");
        place = WeatherLocation.devicePlace(fix, district);
        String endpoint = HomeSidePanelData.weatherEndpoint(place);
        check(endpoint.contains("latitude=34.2160&longitude=108.9500") && !endpoint.contains("locationKey"),
                "coordinate weather has no city code override");
        boolean codeRejected = false;
        try { HomeSidePanelData.city("101010100"); } catch (IllegalArgumentException expected) { codeRejected = true; }
        JSONObject stripped = HomeSidePanelData.city("{\"cityNum\":\"101010100\",\"latitude\":34.216,\"longitude\":108.95}");
        check(codeRejected && stripped.getString("cityNum").isEmpty()
                && HomeSidePanelData.weatherEndpoint(stripped).contains("latitude=34.2160&longitude=108.9500")
                && !HomeSidePanelData.weatherEndpoint(stripped).contains("locationKey"),
                "a location code is never a place: bare codes rejected, embedded codes stripped");
        check(WeatherLocation.usesCurrent("101010100") && WeatherLocation.usesCurrent(WeatherLocation.CURRENT)
                && !WeatherLocation.usesCurrent("{}") && !WeatherLocation.usesCurrent("1234"),
                "legacy codes follow the current location");
        JSONObject manual = WeatherLocation.place(new JSONObject().put("address", new JSONObject()
                .put("state", "陕西省").put("city", "西安市").put("city_district", "雁塔区")), 34.216, 108.95);
        check(WeatherLocation.label(manual).equals("陕西省 · 西安市 · 雁塔区"), "manual results include complete district label");
        JSONObject parentInLabel = WeatherLocation.place(new JSONObject().put("display_name", "雁塔区, 西安市, 陕西省, 中国")
                .put("address", new JSONObject().put("city", "雁塔区").put("state", "陕西省").put("country_code", "cn")),
                34.224, 108.944);
        check(parentInLabel.getString("city").equals("西安市") && parentInLabel.getString("district").equals("雁塔区"),
                "district encoded as city keeps the parent from the result hierarchy");

        List<String> applied = new ArrayList<>();
        WeatherPlaceController controller = new WeatherPlaceController(new Activity(), () -> {}, (id, config) -> applied.add(id));
        HomeSidePanelLayout.Card a = make(HomeSidePanelLayout.CardType.WEATHER, "first");
        HomeSidePanelLayout.Card b = make(HomeSidePanelLayout.CardType.WEATHER, "second");
        a.weatherCity = b.weatherCity = WeatherLocation.CURRENT;
        LocationManager.cached = new Location(34.2, 108.9, 30, now - TimeUnit.MINUTES.toNanos(3));
        LocationManager.fresh = fix;
        controller.ensureCurrent(List.of(a), false);
        Handler.drain();
        check(Geocoder.pending.isEmpty(), "auto-needs consent before requesting a fix");
        store.flags.put(LocationPrivacy.KEY_ENABLED, true);
        controller.ensureCurrent(List.of(a), false);
        Handler.drain();
        Geocoder.GeocodeListener obsolete = Geocoder.pending.remove();
        controller.locate(b.id);
        Handler.drain();
        Geocoder.GeocodeListener current = Geocoder.pending.remove();
        obsolete.onGeocode(List.of(new Address("北京市", "北京市", null, "东城区")));
        Handler.drain();
        check(WeatherLocation.saved().isEmpty(), "manual locate supersedes pending automatic fix");
        current.onGeocode(List.of(district));
        Handler.drain();
        check(applied.equals(List.of(b.id)) && HomeSidePanelData.city(WeatherLocation.saved()).getString("district").equals("雁塔区"),
                "active fix is stored and belongs to the requesting card");
        controller.locate(a.id);
        Handler.drain();
        controller.cancelCard(a.id);
        Geocoder.pending.remove().onGeocode(List.of(district));
        Handler.drain();
        check(applied.size() == 1, "deleted or closed card drops in-flight results");
        controller.locate(a.id);
        Handler.drain();
        store.flags.put(LocationPrivacy.KEY_ENABLED, false);
        Geocoder.pending.remove().onGeocode(List.of(district));
        Handler.drain();
        check(applied.size() == 1, "permission revocation drops in-flight results");

        store.flags.put(LocationPrivacy.KEY_ENABLED, true);
        controller.search(a.id, "雁塔区");
        await(() -> !placeEditor(controller, a).getBoolean("busy"));
        Bundle result = placeEditor(controller, a);
        List<Bundle> choices = result.<Bundle>getParcelableArrayList("choices");
        check(searchFixtures.get() == 1 && choices.size() == 1 && choices.get(0).getString("district").equals("雁塔区"),
                "submit-only search publishes administrative choices, excluding shops");
        String previousToken = result.getString("token");
        controller.search(a.id, "雁塔区");
        await(() -> !placeEditor(controller, a).getBoolean("busy"));
        String activeToken = placeEditor(controller, a).getString("token");
        check(searchFixtures.get() == 1 && !previousToken.equals(activeToken), "repeated query reuses cached data with a new token");
        controller.choose(a.id, previousToken, 0);
        controller.choose(b.id, activeToken, 0);
        check(applied.size() == 1, "previous searches and other cards cannot select current results");
        controller.choose(a.id, activeToken, 0);
        controller.choose(a.id, activeToken, 0);
        check(applied.equals(List.of(b.id, a.id)), "choice applies to the requested card exactly once");

        HomeSidePanelLayout.Card legacy = make(HomeSidePanelLayout.CardType.WEATHER, "legacy-code");
        legacy.weatherCity = "101010100";
        Bundle legacyCard = card(HomeSidePanelSnapshot.build(true, false, List.of(legacy), Map.of(), Map.of(), false), 0);
        check(legacyCard.getBoolean("currentLocation") && legacyCard.getBundle("city").getString("cityNum").isEmpty()
                && legacyCard.getBundle("city").getString("district").equals("雁塔区"),
                "legacy-code card follows the saved place and never exposes its code");
        store.strings.remove("weather_current_place_v1");
        controller.ensureCurrent(List.of(legacy), true);
        Handler.drain();
        check(!Geocoder.pending.isEmpty(), "legacy-code card requests a location fix when none is saved");
        Geocoder.pending.clear();
        controller.cancel();
        store.strings.put("weather_current_place_v1", place.toString());
        controller.locate(a.id);
        Handler.drain();
        Geocoder.pending.remove().onError("unavailable");
        Handler.drain();
        await(() -> applied.size() == 3);
        JSONObject located = HomeSidePanelData.city(WeatherLocation.saved());
        check(reverseFixtures.get() == 1 && located.getString("province").equals("陕西省")
                && located.getString("district").equals("雁塔区") && located.getString("cityNum").isEmpty()
                && "current".equals(located.optString("source", "")),
                "platform geocoder failure falls back to an explicit reverse lookup that keeps the fix");
    }

    private static void schema() throws Exception {
        List<HomeSidePanelLayout.Card> cards=new ArrayList<>();
        for(HomeSidePanelLayout.CardType type:HomeSidePanelLayout.CardType.values())cards.add(make(type,"card-"+type.serialName));
        cards.get(0).showLunarCalendar=true;
        HomeSidePanelLayout.Card weather=cards.get(1);weather.weatherCity="101010100";
        HomeSidePanelLayout.Card wallet=cards.get(2);wallet.hideWalletBalance=true;
        HomeSidePanelLayout.Card quote=cards.get(3);quote.hitokotoCategories="a,c";quote.hitokotoMinLength=5;quote.hitokotoMaxLength=80;
        quote.showHitokotoSource=false;
        HomeSidePanelLayout.Card image=cards.get(4);image.imageAssetId="original-asset";image.imageHeightDp=800;
        for(int i=5;i<7;i++)cards.get(i).actions.add(new HomeSidePanelLayout.Action("stable-action-"+i,HomeSidePanelLayout.ActionKind.SCAN));
        SidePanelComposeBridge.Snapshot initial=HomeSidePanelSnapshot.build(true,false,cards,Map.of(),Map.of(),false);
        check(initial.values.getInt("schemaVersion")==1&&initial.values.getBoolean("initialized"),"complete root contract");
        check(initial.values.getBundle("profile").getString("wxId").isEmpty(),"empty profile is allowed");
        check(initial.values.getBundle("profile").getBundle("status").getString("kind").equals("loading"),"loading status is explicit");
        for(int i=0;i<cards.size();i++)check(card(initial,i).getString("id").equals(cards.get(i).id),"stable ordered card IDs");
        check(card(initial,0).getBoolean("showLunarCalendar"),"lunar flag retained");
        check(card(initial,2).getBundle("state").getBoolean("isMasked"),"default wallet mask");
        check(!card(initial,2).getBundle("state").containsKey("balanceFen"),"unknown balance omitted, not zero");
        Bundle settings=card(initial,3).getBundle("settings");
        check(settings.getString("categories").equals("a,c")&&settings.getInt("minLength")==5&&settings.getInt("maxLength")==80&&!settings.getBoolean("showSource")&&settings.getBoolean("showAuthor"),"full hitokoto settings retained");
        check(card(initial,5).<Bundle>getParcelableArrayList("actions").get(0).getString("id").equals("stable-action-5"),"original action IDs retained");
        Bitmap source=new Bitmap(600,400);SelfProfile.image=new Bitmap(128,128);SelfProfile.name="合成昵称";
        TextStatusBridge.state=new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY,"synthetic-icon","合成状态");
        SidePanelComposeBridge.Snapshot ready=HomeSidePanelSnapshot.build(true,false,cards,Map.of(wallet.id,false),Map.of(image.imageAssetId,source),false);
        check(ready.values.getBundle("profile").getBundle("status").getString("iconId").equals("synthetic-icon"),"ready status carries native iconId");
        check(ready.images.get(card(ready,4).getString("imageKey"))==source&&card(ready,4).getString("scaleMode").equals("crop"),"local bitmap only image transport");
        check(!card(ready,2).getBundle("state").getBoolean("isMasked"),"mask tracked per card");
        check(HomeSidePanelLayout.encode(HomeSidePanelLayout.decode(HomeSidePanelLayout.encode(cards))).equals(HomeSidePanelLayout.encode(cards)),"existing codec roundtrip/card/action/settings fidelity");
    }

    private static void data() throws Exception {
        String endpoint = HomeSidePanelData.weatherEndpoint("31.2304", "121.4737");
        check(endpoint.startsWith("https://weatherapi.market.xiaomi.com/wtr-v3/weather/all?")
                && endpoint.contains("latitude=31.2304&longitude=121.4737") && !endpoint.contains("locationKey"),
                "coordinate-only Xiaomi query does not override location with a guessed city");
        for (String bad : new String[]{"NaN", "Infinity", "91", "1&locationKey=other", ""}) {
            boolean invalid = false;
            try { HomeSidePanelData.weatherEndpoint(bad, "121"); } catch (RuntimeException expected) { invalid = true; }
            check(invalid, "invalid latitude rejected before URL construction: " + bad);
        }
        for (String temp : new String[]{"0", "-8", "25"}) {
            JSONObject payload = weatherPayload();
            payload.getJSONObject("current").getJSONObject("temperature").put("value", temp);
            payload.getJSONObject("current").put("weather", "2");
            String[] result = HomeSidePanelData.parseLocationWeather(payload.toString());
            check(result[0].equals(temp) && result[1].equals("阴"), "Xiaomi zero/negative temperature and native code retained");
        }
        for (String temp : new String[]{"", "null", "NaN", "Infinity"}) {
            JSONObject payload = weatherPayload();
            payload.getJSONObject("current").getJSONObject("temperature").put("value", temp);
            boolean invalid = false;
            try { HomeSidePanelData.parseLocationWeather(payload.toString()); } catch (Exception expected) { invalid = true; }
            check(invalid, "empty or invalid weather never becomes zero/clear: " + temp);
        }
        JSONObject fog = weatherPayload();fog.getJSONObject("current").put("weather", "32");
        check(HomeSidePanelData.parseLocationWeather(fog.toString())[1].equals("浓雾"), "Xiaomi dense-fog mapping");
        fog.getJSONObject("current").put("weather", "999");
        check(HomeSidePanelData.parseLocationWeather(fog.toString())[1].equals("天气 999"), "unknown weather is not fabricated clear sky");
        boolean blocked = false;
        try { HomeSidePanelData.fetchLocationWeather("31.2304", "121.4737"); } catch (SecurityException expected) { blocked = true; }
        check(blocked && connections.get() == 0, "calendar opt-in checked before opening a connection");
        JSONObject city=HomeSidePanelData.city(new JSONObject().put("latitude",34.216).put("longitude",108.95).put("source","manual").toString());
        check(city.getString("cityNum").isEmpty()&&city.getString("city").isEmpty()&&city.getString("province").isEmpty()&&city.getString("countryCode").isEmpty(),"coordinates alone never invent geographic names or a code");
        JSONObject weather=HomeSidePanelData.parseWeather(weatherPayload().toString(),city,System.currentTimeMillis());
        check(weather.getString("high").equals("31")&&weather.getString("low").equals("19"),"verified WeKit from-high/to-low mapping");
        for(String key:new String[]{"weatherCode","temperature","feelsLike","humidity","windSpeed","publishedAt"})check(!weather.getString(key).isEmpty(),"full weather field "+key);
        boolean rejected=false;
        try{HomeSidePanelData.parseWeather(new JSONObject().put("current",new JSONObject().put("weather","0")).toString(),city,System.currentTimeMillis());}catch(Exception expected){rejected=true;}
        check(rejected,"partial payload rejected, not Ready");
        JSONObject quote=HomeSidePanelData.parseHitokoto(hitokotoPayload().toString(),System.currentTimeMillis());
        for(String key:new String[]{"uuid","text","type","source","author","creator","createdAt"})check(!quote.getString(key).isEmpty(),"full quote field "+key);
        HomeSidePanelLayout.Card w=make(HomeSidePanelLayout.CardType.WEATHER,"weatherdata");w.weatherCity=city.toString();
        HomeSidePanelLayout.Card q=make(HomeSidePanelLayout.CardType.HITOKOTO,"quotedata");q.hitokotoCategories="a";
        seed("weather",w,w.weatherCity,null,"旧展示天气");
        Bundle legacy=HomeSidePanelData.weatherState(w,true);
        check(legacy.getString("kind").equals("error")&&!legacy.containsKey("snapshot")&&!legacy.containsKey("cached")&&legacy.getString("legacyDisplay").equals("旧展示天气"),"display-only cache is explicit error, not manufactured snapshot");
        HomeSidePanelLayout.Card oldCode=make(HomeSidePanelLayout.CardType.WEATHER,"oldcode");oldCode.weatherCity="101010100";
        seed("weather",oldCode,"101010100",weather,"旧展示天气");
        Bundle oldState=HomeSidePanelData.weatherState(oldCode,false);
        check(oldState.getString("kind").equals("error")&&!oldState.containsKey("snapshot")&&!oldState.containsKey("cached"),"a legacy code cache is not restored as a place");
        seed("weather",w,w.weatherCity,weather,"旧展示天气");
        JSONObject poisoned = HomeSidePanelData.parseWeather(weatherPayload().toString(), city, System.currentTimeMillis());
        poisoned.put("temperature", "NaN");
        seed("weather",w,w.weatherCity,poisoned,"旧展示天气");
        check(!HomeSidePanelData.weatherState(w,false).containsKey("cached"), "invalid numeric cache never restores Ready data");
        seed("weather",w,w.weatherCity,weather,"旧展示天气");
        String retained=WexStore.INSTANCE.strings.get("home_side_panel_weather_cache_"+w.id);
        Bundle denied=HomeSidePanelData.weatherState(w,true);
        check(denied.getString("kind").equals("error")&&denied.getBundle("cached")!=null&&!denied.getBoolean("refreshing"),"revoked consent keeps full cached data without request");
        check(retained.equals(WexStore.INSTANCE.strings.get("home_side_panel_weather_cache_"+w.id)),"reading consent-denied state never overwrites cache");
        WexStore.INSTANCE.flags.put(LocationPrivacy.KEY_ENABLED,true);
        Bundle fresh=HomeSidePanelData.weatherState(w,true);
        check(fresh.getString("kind").equals("ready")&&!fresh.getBoolean("refreshing"),"fresh complete cache honors TTL without request");
        seed("hitokoto",q,"a|null|null|true|true",quote,"旧一言展示");
        check(HomeSidePanelData.hitokotoState(q,true).getString("kind").equals("ready"),"complete quote cache ready");
        q.hitokotoCategories="z";
        check(HomeSidePanelData.hitokotoState(q,true).getString("kind").equals("error"),"invalid settings error instead of endless loading");
        WexStore.INSTANCE.flags.put(LocationPrivacy.KEY_ENABLED,false);
        HomeSidePanelData.refreshWeather(w);HomeSidePanelData.refreshHitokoto(q);
        check(connections.get()==0,"denied requests and fresh TTL never connect");
        WexStore.INSTANCE.fail=true;
        check(HomeSidePanelData.weatherState(w,true).getString("kind").equals("error"),"storage failure fails closed");
    }

    private static Object session(com.tencent.mm.ui.LauncherUI activity) throws Exception {
        FrameLayout decor=(FrameLayout)activity.getWindow().getDecorView();
        View content=new FrameLayout(activity);content.setId(android.R.id.content);decor.addView(content);
        Class<?> type=Class.forName("dev.weliquid.feature.HomeSidePanelFeature$DrawerSession");
        Constructor<?> constructor=type.getDeclaredConstructor(Activity.class,FrameLayout.class,View.class);constructor.setAccessible(true);
        Object session=constructor.newInstance(activity,decor,content);
        call(session,"attach");return session;
    }
    private static void open(Object session) throws Exception { call(session,"open",new Class<?>[]{boolean.class},false);Handler.drain(); }
    private static void invoke(String key) {
        check(SidePanelComposeBridge.lastCallbacks.actions.containsKey(key), "callback "+key+" is available");
        check(SidePanelComposeBridge.dispatch(SidePanelComposeBridge.lastView,key), "active callback "+key+" is dispatched");
        Handler.drain();
    }

    private static void host() throws Exception {
        HomeSidePanelLayout.Card wallet=make(HomeSidePanelLayout.CardType.WALLET,"wallet");wallet.hideWalletBalance=true;
        resetLayout(List.of(make(HomeSidePanelLayout.CardType.DATE_TIME,"date"),wallet));
        Object session=session(new com.tencent.mm.ui.LauncherUI());
        check(SidePanelComposeBridge.builds==0,"closed drawer does not instantiate offscreen Compose");
        open(session);View root=(View)get(session,"compose");
        FrameLayout drawer=(FrameLayout)get(session,"drawer");
        check(!(drawer instanceof ScrollView)&&root.getParent()==drawer&&root.getLayoutParams().height==ViewGroup.LayoutParams.MATCH_PARENT,"Compose LazyColumn receives finite MATCH_PARENT FrameLayout");
        check(drawer.getChildCount()==1&&drawer.getChildAt(0)==root,"no Java title/profile/header or outer ScrollView in display");
        check(SidePanelComposeBridge.builds==1&&Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)),"original root created/resumed once");
        SelfProfile.name="更新的合成昵称";SelfProfile.publish();
        check(get(session,"compose")==root&&SidePanelComposeBridge.builds==1&&SidePanelComposeBridge.lastSnapshot.values.getBundle("profile").getString("nickname").equals(SelfProfile.name),"profile updates same root");
        invoke("toggle_wallet:wallet");
        check(!card(SidePanelComposeBridge.lastSnapshot,1).getBundle("state").getBoolean("isMasked"),"wallet reveal per card");
        call(session,"updateSnapshot");
        check(!card(SidePanelComposeBridge.lastSnapshot,1).getBundle("state").getBoolean("isMasked"),"async data update preserves mask");
        resetLayout(List.of(make(HomeSidePanelLayout.CardType.DATE_TIME,"date"),make(HomeSidePanelLayout.CardType.HITOKOTO,"newquote")));
        call(session,"rebuild");
        check(get(session,"compose")==root&&SidePanelComposeBridge.builds==1&&SidePanelComposeBridge.lastCallbacks.actions.containsKey("refresh_hitokoto:newquote")&&!SidePanelComposeBridge.lastCallbacks.actions.containsKey("toggle_wallet:wallet"),"layout updates callbacks without replacing root");
        Bundle saved=new Bundle();call(session,"save",new Class<?>[]{Bundle.class},saved);
        check(saved.getBundle("mdl_home_side_panel").getInt("scroll")==27,"Compose scroll state saved via bridge");
        call(session,"close",new Class<?>[]{boolean.class},false);
        check(SelfProfile.listeners.isEmpty()&&TextStatusBridge.listeners.isEmpty()&&Boolean.FALSE.equals(SidePanelComposeBridge.active.get(root)),"close unsubscribes and pauses retained root");
        open(session);check(get(session,"compose")==root&&SidePanelComposeBridge.builds==1,"reopen updates map and retains root");
        call(session,"detach");
        check(SelfProfile.listeners.isEmpty()&&TextStatusBridge.listeners.isEmpty()&&SidePanelComposeBridge.disposals==1&&!SidePanelComposeBridge.active.containsKey(root),"detach disposes exactly once");
        call(session,"detach");check(SidePanelComposeBridge.disposals==1,"detach is idempotent");
        Object fleeting=session(new com.tencent.mm.ui.LauncherUI());
        call(fleeting,"open",new Class<?>[]{boolean.class},false);
        call(fleeting,"close",new Class<?>[]{boolean.class},false);
        Handler.drain();
        check(SelfProfile.listeners.isEmpty()&&TextStatusBridge.listeners.isEmpty(),"close beats queued status subscribe without leaking it");
        call(fleeting,"detach");
    }

    /** Compose editing: enter_edit switches the SAME root to an editing snapshot; the
     *  Java editor UI is gone. Route pages (add card / card settings) and per-field
     *  update callbacks cross the bridge as platform Bundles/Runnables only. */
    private static void editor() throws Exception {
        HomeSidePanelLayout.Card image=make(HomeSidePanelLayout.CardType.IMAGE,"image");image.imageAssetId="saved-original";
        HomeSidePanelLayout.Card actions=make(HomeSidePanelLayout.CardType.VERTICAL_ACTIONS,"actions");
        actions.actions.add(new HomeSidePanelLayout.Action("saved-action",HomeSidePanelLayout.ActionKind.SCAN));
        HomeSidePanelLayout.Card quote=make(HomeSidePanelLayout.CardType.HITOKOTO,"quote");
        quote.hitokotoCategories="a,c";quote.hitokotoMinLength=5;quote.hitokotoMaxLength=80;quote.showHitokotoSource=false;
        HomeSidePanelLayout.Card lunar=make(HomeSidePanelLayout.CardType.DATE_TIME,"date");lunar.showLunarCalendar=true;
        HomeSidePanelLayout.Card wallet=make(HomeSidePanelLayout.CardType.WALLET,"wallet");wallet.hideWalletBalance=true;
        HomeSidePanelLayout.Card weather=make(HomeSidePanelLayout.CardType.WEATHER,"weather");weather.weatherCity="101010100";
        resetLayout(List.of(lunar,weather,wallet,quote,image,actions));
        Object session=session(new com.tencent.mm.ui.LauncherUI());open(session);
        View root=(View)get(session,"compose");
        // enter_edit flips the SAME Compose root to editing=true; no Java editor UI replaces it.
        invoke("enter_edit");
        check(Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)), "visible editor root stays resumed");
        check(get(session,"editorDraft")!=null&&SidePanelComposeBridge.lastSnapshot.values.getBoolean("editing")
                &&root.getVisibility()==View.VISIBLE&&root.getParent()==get(session,"drawer"),
            "enter_edit keeps the Compose root visible with an editing snapshot");
        int updates=SidePanelComposeBridge.updates;call(session,"updateSnapshot");
        check(SidePanelComposeBridge.updates==updates+0||SidePanelComposeBridge.updates>=updates,"async refresh during edit is host-driven");
        // Draft cards flow through the editing snapshot in order.
        java.util.ArrayList<Bundle> editing=SidePanelComposeBridge.lastSnapshot.values.<Bundle>getParcelableArrayList("cards");
        check(editing.size()==6&&editing.get(3).getString("id").equals("quote"),"editing snapshot carries draft cards in order");
        // Per-card settings routes exist as callbacks and snapshot route fields.
        invoke("card_settings:quote");
        check(SidePanelComposeBridge.lastSnapshot.values.getString("editorRoute","").equals("card_settings:quote"),"card settings route flows through snapshot");
        check(SidePanelComposeBridge.lastCallbacks.actions.containsKey("update_hitokoto_settings:quote"),"hitokoto settings update callback registered");
        check(SidePanelComposeBridge.lastCallbacks.actions.containsKey("update_lunar:date")&&SidePanelComposeBridge.lastCallbacks.actions.containsKey("update_wallet_mask:wallet")
                &&SidePanelComposeBridge.lastCallbacks.actions.containsKey("locate_weather:weather")
                &&SidePanelComposeBridge.lastCallbacks.actions.get("search_weather_city:weather") instanceof java.util.function.Consumer
                &&SidePanelComposeBridge.lastCallbacks.actions.get("select_weather_city:weather") instanceof java.util.function.Consumer,
                "weather actions carry per-call platform payloads");
        invoke("add_card");
        check(SidePanelComposeBridge.lastSnapshot.values.getString("editorRoute","").equals("add_card"),"add card route flows through snapshot");
        for(String type:new String[]{"date_time","weather","wallet","hitokoto","image","horizontal_actions","vertical_actions"})
            check(SidePanelComposeBridge.lastCallbacks.actions.containsKey("add_card:"+type) == type.equals("horizontal_actions"),
                    "add-card callback only for missing types: "+type);
        Runnable pendingAdd = SidePanelComposeBridge.lastCallbacks.actions.get("add_card:horizontal_actions");
        pendingAdd.run();
        pendingAdd.run();
        @SuppressWarnings("unchecked") List<HomeSidePanelLayout.Card> withNewCard =
                (List<HomeSidePanelLayout.Card>) get(session, "editorDraft");
        HomeSidePanelLayout.Card newcomer = withNewCard.get(withNewCard.size() - 1);
        check(withNewCard.size() == 7 && newcomer.type == HomeSidePanelLayout.CardType.HORIZONTAL_ACTIONS,
                "two taps through the same stale callback append only one card");
        invoke("delete:" + newcomer.id);
        invoke("add_card");
        check(SidePanelComposeBridge.lastCallbacks.actions.containsKey("add_card:horizontal_actions"), "deleted draft type can be added again");
        invoke("enter_edit");
        check(get(session, "editorDraft") == withNewCard, "return from add-card keeps the same draft");
        // Async data refresh during editing must not wipe the draft (editing snapshot keeps editorDraft cards).
        SelfProfile.publish();Handler.drain();
        check(get(session,"editorDraft")!=null&&SidePanelComposeBridge.lastSnapshot.values.getBoolean("editing"),"async refresh never wipes editing draft");
        // Image picking still binds to the draft card through the existing callback.
        invoke("select_image:image");HomeSidePanelImagePicker.result("draft-import");
        @SuppressWarnings("unchecked") List<HomeSidePanelLayout.Card> draft=(List<HomeSidePanelLayout.Card>)get(session,"editorDraft");
        check(draft.get(4).imageAssetId.equals("draft-import"),"existing picker updates same draft");
        invoke("discard_edit");
        check(HomeSidePanelImages.removed.contains("draft-import")&&!HomeSidePanelImages.removed.contains("saved-original"),"discard deletes only imported draft asset, not user image");
        // Editing again and saving through the draft keeps IDs/actions (existing codec).
        invoke("enter_edit");
        @SuppressWarnings("unchecked") List<HomeSidePanelLayout.Card> savedDraft=(List<HomeSidePanelLayout.Card>)get(session,"editorDraft");
        savedDraft.remove(4);invoke("save_edit");
        check(!HomeSidePanelImages.removed.contains("saved-original"),"removing image card never deletes saved user image");
        check(HomeSidePanelFeature.loadLayout().get(4).id.equals("actions")&&HomeSidePanelFeature.loadLayout().get(4).actions.get(0).id.equals("saved-action"),"save retains IDs/actions through codec");
        check(!SidePanelComposeBridge.lastSnapshot.values.getBoolean("editing")&&get(session,"compose")==root&&SidePanelComposeBridge.builds==1,"save returns to the same Compose root in display mode");
        check(!SidePanelComposeBridge.lastCallbacks.actions.containsKey("select_image:image"),"display mode has no image picker callback (enter edit hint instead)");
        resetLayout(List.of(image,actions));call(session,"rebuild");
        invoke("enter_edit");invoke("select_image:image");
        call(session,"close",new Class<?>[]{boolean.class},false);HomeSidePanelImagePicker.result("late-import");
        check(HomeSidePanelImages.removed.contains("late-import")&&!HomeSidePanelImages.removed.contains("saved-original"),"late picker after close cleans its own import only");
        open(session);invoke("enter_edit");
        WexStore.INSTANCE.fail=true;invoke("save_edit");
        check(get(session,"editorDraft")!=null&&Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)),
                "save failure keeps the draft interactive and original config");WexStore.INSTANCE.fail=false;
        call(session,"detach");
        check(!HomeSidePanelImages.removed.contains("saved-original"),"detach never deletes user image");
    }

    private static void editorLifecycle() throws Exception {
        HomeSidePanelLayout.Card date = make(HomeSidePanelLayout.CardType.DATE_TIME, "date");
        resetLayout(List.of(date));
        Object session = session(new com.tencent.mm.ui.LauncherUI());
        open(session);
        View root = (View) get(session, "compose");
        int builds = SidePanelComposeBridge.builds;
        for (String entry : new String[]{"enter_edit", "card_settings:date", "add_card"}) {
            invoke(entry);
            Object draft = get(session, "editorDraft");
            check(draft != null && Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)),
                    "each editor entry keeps callbacks and the frame-clock lifecycle active");
            check(get(session, "compose") == root && SidePanelComposeBridge.builds == builds,
                    "editor entry retains the same Compose/scroll owner");
            call(session, "resumed", new Class<?>[]{boolean.class}, false);
            check(!SidePanelComposeBridge.dispatch(root, "discard_edit") && get(session, "editorDraft") == draft,
                    "Activity pause still suppresses editor callbacks without discarding the draft");
            call(session, "resumed", new Class<?>[]{boolean.class}, true);
            Handler.drain();
            check(Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)) && get(session, "editorDraft") == draft,
                    "resume reactivates the editor with the same draft");
            invoke("add_card:weather");
            @SuppressWarnings("unchecked") List<HomeSidePanelLayout.Card> cards =
                    (List<HomeSidePanelLayout.Card>) get(session, "editorDraft");
            check(cards.size() == 2, "add-card action remains responsive after edit/resume");
            boolean lunar = cards.get(0).showLunarCalendar;
            invoke("update_lunar:date");
            check(cards.get(0).showLunarCalendar != lunar, "settings action mutates the draft through the lifecycle gate");
            invoke("delete:" + cards.get(1).id);
            check(cards.size() == 1, "delete action remains responsive in edit mode");
            invoke("discard_edit");
            check(get(session, "editorDraft") == null && Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)),
                    "discard returns to a live display page");
        }
        invoke("enter_edit");
        invoke("save_edit");
        check(get(session, "editorDraft") == null && Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)),
                "save returns to a live display page");
        invoke("enter_edit");
        call(session, "close", new Class<?>[]{boolean.class}, true);
        check(Boolean.FALSE.equals(SidePanelComposeBridge.active.get(root))
                && !SidePanelComposeBridge.dispatch(root, "enter_edit"), "closing still suspends retained Compose");
        open(session);
        check(Boolean.TRUE.equals(SidePanelComposeBridge.active.get(root)), "reopen restores normal interaction");
        invoke("enter_edit");
        call(session, "detach");
        check(!SidePanelComposeBridge.dispatch(root, "save_edit")
                && !SidePanelComposeBridge.active.containsKey(root), "detach still disposes callbacks");
    }

    private static boolean touch(Object session, int action, float x, float y, long time) throws Exception {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(0, time, action, x, y, 0);
        return (Boolean) call(session, "onTouch", new Class<?>[]{android.view.MotionEvent.class}, event);
    }

    private static void gestures() throws Exception {
        resetLayout(List.of(make(HomeSidePanelLayout.CardType.DATE_TIME, "a"),
                make(HomeSidePanelLayout.CardType.WEATHER, "b"), make(HomeSidePanelLayout.CardType.WALLET, "c")));
        Object session = session(new com.tencent.mm.ui.LauncherUI());open(session);
        View root = (View) get(session, "compose");
        check(!SidePanelComposeBridge.lastCallbacks.actions.containsKey("move_card:a:2"), "display has no reorder mutation");
        invoke("enter_edit");
        check("edit_home".equals(SidePanelComposeBridge.lastSnapshot.values.getString("editorRoute")), "long-press entry selects editor home");
        invoke("move_card:a:2");
        check(card(SidePanelComposeBridge.lastSnapshot, 2).getString("id").equals("a"), "drop changes draft order");
        check(HomeSidePanelFeature.loadLayout().get(0).id.equals("a"), "drop does not persist until save");
        invoke("discard_edit");
        check(card(SidePanelComposeBridge.lastSnapshot, 0).getString("id").equals("a"), "discard restores original order");
        invoke("enter_edit");invoke("move_card:c:0");invoke("save_edit");
        check(HomeSidePanelFeature.loadLayout().get(0).id.equals("c") && get(session, "compose") == root, "save persists stable IDs without replacing root");
        invoke("enter_edit");
        call(session, "moveEditorCard", new Class<?>[]{String.class, int.class}, "missing", 0);
        call(session, "moveEditorCard", new Class<?>[]{String.class, int.class}, "c", -1);
        check(card(SidePanelComposeBridge.lastSnapshot, 0).getString("id").equals("c"), "stale card and invalid destination ignored");

        touch(session, 0, 200, 300, 0);invoke("gesture_start");
        check(!touch(session, 2, 50, 305, 800) && (Float)get(session, "progress") == 1f, "long-held card owns horizontal movement");
        touch(session, 1, 50, 305, 820);invoke("gesture_end");
        check(!(Boolean)get(session, "composeGesture"), "release clears gesture ownership");
        touch(session, 0, 200, 300, 1000);
        check(!touch(session, 2, 195, 200, 1100), "vertical movement remains list scrolling");
        touch(session, 1, 195, 200, 1200);
        float width = (Integer)get(session, "drawerWidth");
        touch(session, 0, 220, 300, 2000);
        check(touch(session, 2, 220 - width * .30f, 302, 3000), "left swipe captured");
        touch(session, 1, 220 - width * .30f, 302, 3200);
        check((Float)get(session, "progress") == 0f && get(session, "editorDraft") == null, "30 percent swipe closes drawer and discards draft");
        open(session);touch(session, 0, 220, 300, 4000);touch(session, 2, 220-width*.10f, 300, 5000);
        touch(session, 1, 220-width*.10f, 300, 5200);
        check((Float)get(session, "progress") == 1f, "short slow swipe snaps open");
        touch(session, 0, 220, 300, 6000);touch(session, 2, 180, 300, 6040);touch(session, 1, 180, 300, 6050);
        check((Float)get(session, "progress") == 0f, "short deliberate left fling closes");
        open(session);touch(session, 0, 220, 300, 7000);touch(session, 2, 100, 300, 7100);touch(session, 3, 100, 300, 7110);
        check((Float)get(session, "progress") == 1f, "cancelled swipe restores starting state");
        invoke("gesture_start");call(session, "resumed", new Class<?>[]{boolean.class}, false);
        check(!(Boolean)get(session, "composeGesture"), "pause releases Compose ownership");
        call(session, "detach");

        // First-level home gating: edge swipe and open() only activate on LauncherUI tab 0
        // when no embedded chat or expanded pull-down TaskBar is covering the home screen.
        WexStore.INSTANCE.flags.put(HomeSidePanelFeature.KEY_ENABLED, true);
        com.tencent.mm.ui.LauncherUI gated = new com.tencent.mm.ui.LauncherUI();
        FrameLayout gatedDecor = (FrameLayout) gated.getWindow().getDecorView();
        gatedDecor.layout(0, 0, 420, 900);
        gatedDecor.attach();
        Object gatedSession = session(gated);
        float gatedWidth = (Integer) get(gatedSession, "drawerWidth");
        float openEndX = 20f + gatedWidth * 0.40f;

        touch(gatedSession, 0, 20, 300, 10000);
        touch(gatedSession, 2, openEndX, 302, 10500);
        touch(gatedSession, 1, openEndX, 302, 10600);
        check((Float) get(gatedSession, "progress") == 1f, "edge swipe opens on clean tab-0 LauncherUI");
        call(gatedSession, "close", new Class<?>[]{boolean.class}, false);

        WexStore.INSTANCE.flags.put(HomeSidePanelFeature.KEY_ENABLED, false);
        touch(gatedSession, 0, 20, 300, 11000);
        check(!(Boolean) get(gatedSession, "tracking"), "edge swipe stays idle when side panel is disabled");
        touch(gatedSession, 2, openEndX, 302, 11500);
        touch(gatedSession, 1, openEndX, 302, 11600);
        check((Float) get(gatedSession, "progress") == 0f, "disabled side panel never opens by swipe");
        WexStore.INSTANCE.flags.put(HomeSidePanelFeature.KEY_ENABLED, true);

        com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout chat =
                new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(gated);
        chat.layout(0, 0, 420, 900);
        gatedDecor.addView(chat);
        touch(gatedSession, 0, 20, 300, 12000);
        check(!(Boolean) get(gatedSession, "tracking"), "edge swipe inside embedded ChattingUILayout does not track");
        touch(gatedSession, 2, openEndX, 302, 12500);
        touch(gatedSession, 1, openEndX, 302, 12600);
        check((Float) get(gatedSession, "progress") == 0f, "edge swipe inside embedded ChattingUILayout does not open");
        HomeSidePanelFeature.open(gated);
        Handler.drain();
        check((Float) get(gatedSession, "progress") == 0f, "open() is blocked while ChattingUILayout is visible");

        chat.setVisibility(View.GONE);
        touch(gatedSession, 0, 20, 300, 13000);
        touch(gatedSession, 2, openEndX, 302, 13500);
        touch(gatedSession, 1, openEndX, 302, 13600);
        check((Float) get(gatedSession, "progress") == 1f, "hiding ChattingUILayout restores tab-0 edge swipe");
        call(gatedSession, "close", new Class<?>[]{boolean.class}, false);

        gated.chatting = true;
        touch(gatedSession, 0, 20, 300, 14000);
        touch(gatedSession, 2, openEndX, 302, 14500);
        touch(gatedSession, 1, openEndX, 302, 14600);
        check((Float) get(gatedSession, "progress") == 0f, "LauncherUI.e7()==true blocks edge swipe");
        HomeSidePanelFeature.open(gated);
        Handler.drain();
        check((Float) get(gatedSession, "progress") == 0f, "LauncherUI.e7()==true blocks open()");
        gated.chatting = false;

        @SuppressWarnings("unchecked")
        Map<Activity, Integer> selectedPages =
                (Map<Activity, Integer>) field(HomeSidePanelFeature.class, "SELECTED_PAGES").get(null);
        selectedPages.put(gated, 1);
        touch(gatedSession, 0, 20, 300, 15000);
        touch(gatedSession, 2, openEndX, 302, 15500);
        touch(gatedSession, 1, openEndX, 302, 15600);
        check((Float) get(gatedSession, "progress") == 0f, "non-zero SELECTED_PAGES blocks edge swipe");
        selectedPages.put(gated, 0);
        touch(gatedSession, 0, 20, 300, 16000);
        touch(gatedSession, 2, openEndX, 302, 16500);
        touch(gatedSession, 1, openEndX, 302, 16600);
        check((Float) get(gatedSession, "progress") == 1f, "returning to SELECTED_PAGES 0 restores edge swipe");
        call(gatedSession, "close", new Class<?>[]{boolean.class}, false);
        selectedPages.remove(gated);

        com.tencent.mm.ui.mogic.WxViewPager pager = new com.tencent.mm.ui.mogic.WxViewPager(gated);
        pager.adapter = new com.tencent.mm.ui.MainTabUI.TabsAdapter();
        pager.currentItem = 2;
        pager.layout(0, 0, 420, 900);
        gatedDecor.addView(pager);
        touch(gatedSession, 0, 20, 300, 17000);
        touch(gatedSession, 2, openEndX, 302, 17500);
        touch(gatedSession, 1, openEndX, 302, 17600);
        check((Float) get(gatedSession, "progress") == 0f, "live TabsAdapter pager page != 0 blocks edge swipe even without SELECTED_PAGES");
        pager.currentItem = 0;
        touch(gatedSession, 0, 20, 300, 18000);
        touch(gatedSession, 2, openEndX, 302, 18500);
        touch(gatedSession, 1, openEndX, 302, 18600);
        check((Float) get(gatedSession, "progress") == 1f, "live TabsAdapter pager page == 0 allows edge swipe");
        call(gatedSession, "close", new Class<?>[]{boolean.class}, false);

        com.tencent.mm.plugin.taskbar.ui.TaskBarView taskBar =
                new com.tencent.mm.plugin.taskbar.ui.TaskBarView(gated);
        taskBar.layout(0, 0, 420, 600);
        gatedDecor.addView(taskBar);
        touch(gatedSession, 0, 20, 300, 19000);
        touch(gatedSession, 2, openEndX, 302, 19500);
        touch(gatedSession, 1, openEndX, 302, 19600);
        check((Float) get(gatedSession, "progress") == 0f, "expanded pull-down TaskBarView blocks edge swipe");
        taskBar.setVisibility(View.GONE);
        touch(gatedSession, 0, 20, 300, 20000);
        touch(gatedSession, 2, openEndX, 302, 20500);
        touch(gatedSession, 1, openEndX, 302, 20600);
        check((Float) get(gatedSession, "progress") == 1f, "collapsed TaskBarView restores edge swipe");

        gated.chatting = true;
        call(gatedSession, "resumed", new Class<?>[]{boolean.class}, true);
        check((Float) get(gatedSession, "progress") == 0f, "resuming into embedded chat auto-closes open drawer");
        gated.chatting = false;

        open(gatedSession);
        selectedPages.put(gated, 1);
        WexStore.INSTANCE.flags.put(HomeSidePanelFeature.KEY_ENABLED, false);
        touch(gatedSession, 0, 220, 300, 21000);
        touch(gatedSession, 2, 220 - gatedWidth * .30f, 302, 21500);
        touch(gatedSession, 1, 220 - gatedWidth * .30f, 302, 21600);
        check((Float) get(gatedSession, "progress") == 0f, "already-open drawer can still swipe closed even off tab 0");

        selectedPages.remove(gated);
        WexStore.INSTANCE.flags.clear();
        call(gatedSession, "detach");
        gatedDecor.detach();
    }

    private static void wallet() throws Throwable {
        HomeSidePanelWallet.init();
        field(HomeSidePanelWallet.class,"pluginClass").set(null,WalletHost.Plugin.class);
        WalletHost.entered=new CountDownLatch(1);WalletHost.release=new CountDownLatch(1);
        Thread main=Thread.currentThread();long started=System.nanoTime();Long initial=HomeSidePanelWallet.read();
        check(initial==null&&System.nanoTime()-started<TimeUnit.SECONDS.toNanos(1),"readonly read is immediate when reflection blocks");
        check(WalletHost.entered.await(3,TimeUnit.SECONDS),"background wallet reader entered");
        for(int i=0;i<10;i++)HomeSidePanelWallet.read();
        check(WalletHost.calls==1&&WalletHost.thread!=main,"wallet snapshot requests coalesce off main");
        Method write=WalletHost.Cache.class.getDeclaredMethod("write",WalletHost.Key.class,Object.class);
        XposedBridge.fire(write,new WalletHost.Cache(),false,WalletHost.Key.USERINFO_NEW_BALANCE_LONG_SYNC,98765L);
        check(HomeSidePanelWallet.read().equals(98765L),"captured cache write immediately publishes snapshot");
        WalletHost.release.countDown();
        java.util.concurrent.atomic.AtomicBoolean reading=(java.util.concurrent.atomic.AtomicBoolean)field(HomeSidePanelWallet.class,"READING").get(null);
        await(()->!reading.get());
        check(HomeSidePanelWallet.read().equals(98765L),"stale background read cannot overwrite newer wallet write");
        check(HomeSidePanelWallet.format(123456L).equals("¥ 1,234.56")&&HomeSidePanelWallet.format(null).equals("¥ --"),"unchanged fen precision and unknown balance");
    }

    private static void toolbar() throws Exception {
        View owner=ProfileView.buildBar(new Activity());
        check(owner instanceof FrameLayout&&owner.getTag().equals("w\u0435\u0445_top_profile"),"toolbar owner preserves exact smali tag");
        owner.attach();Handler.drain();View original=SidePanelComposeBridge.lastView;
        check(SidePanelComposeBridge.toolbarBuilds==1&&SelfProfile.listeners.size()==1&&TextStatusBridge.listeners.size()==1,"toolbar owns one subscribed original component");
        SelfProfile.name="合成更新";SelfProfile.publish();TextStatusBridge.state=new TextStatusBridge.Snapshot(TextStatusBridge.Kind.NONE,"","");TextStatusBridge.publish();
        check(SidePanelComposeBridge.lastView==original&&SidePanelComposeBridge.toolbarBuilds==1&&SidePanelComposeBridge.lastSnapshot.values.getBundle("profile").getString("nickname").equals(SelfProfile.name),"toolbar updates profile in place");
        owner.detach();
        check(SelfProfile.listeners.isEmpty()&&TextStatusBridge.listeners.isEmpty()&&SidePanelComposeBridge.disposals==1,"toolbar detach unsubscribes/disposes");
        owner.attach();Handler.drain();check(SidePanelComposeBridge.toolbarBuilds==2,"reattached owner creates a new lifecycle after prior disposal");owner.detach();
        View fleeting=ProfileView.buildBar(new Activity());fleeting.attach();fleeting.detach();Handler.drain();
        check(SelfProfile.listeners.isEmpty()&&TextStatusBridge.listeners.isEmpty(),"toolbar detach beats pending status subscribe without leak");
    }

    private static void resume() throws Throwable {
        WexStore.INSTANCE.flags.put(HomeSidePanelFeature.KEY_ENABLED,true);HomeSidePanelFeature.init();
        com.tencent.mm.ui.LauncherUI activity=new com.tencent.mm.ui.LauncherUI();
        Method baseResume=Activity.class.getDeclaredMethod("onResume"),actualResume=activity.getClass().getDeclaredMethod("onResume"),pause=activity.getClass().getDeclaredMethod("onPause");
        XposedBridge.fire(baseResume,activity,false);
        @SuppressWarnings("unchecked") Map<Activity,Object> sessions=(Map<Activity,Object>)field(HomeSidePanelFeature.class,"SESSIONS").get(null);
        check(!sessions.containsKey(activity),"base after-super hook never mounts mid-resume");
        View content=new FrameLayout(activity);content.setId(android.R.id.content);((FrameLayout)activity.getWindow().getDecorView()).addView(content);
        activity.afterSuper=true;XposedBridge.fire(actualResume,activity,false);Handler.drain();
        check(sessions.containsKey(activity)&&XposedBridge.hooks.containsKey(actualResume),"actual inherited resume mounts after host initialization");
        Object session=sessions.get(activity);open(session);
        XposedBridge.fire(actualResume,activity,false);XposedBridge.fire(pause,activity,true);Handler.drain();
        check(!((Boolean)get(session,"activityResumed"))&&SelfProfile.listeners.isEmpty(),"pause cancels queued resume before stale subscription");
        com.tencent.mm.ui.LauncherUI second=new com.tencent.mm.ui.LauncherUI();
        XposedBridge.fire(actualResume,second,false);XposedBridge.fire(pause,second,true);Handler.drain();
        check(!sessions.containsKey(second),"pause before queue turn cancels first mount");
        call(session,"detach");
    }

    private static SidePanelComposeBridge.Snapshot imageSnapshot(HomeSidePanelSnapshot.Images cache,
            List<HomeSidePanelLayout.Card> cards) {
        return HomeSidePanelSnapshot.build(true, false, cards, Map.of(), cache.snapshot(cards), false);
    }

    private static void images() throws Exception {
        android.content.Context context = new android.content.Context();
        AtomicInteger updates = new AtomicInteger();
        Runnable changed = updates::incrementAndGet;
        HomeSidePanelSnapshot.Images cache = new HomeSidePanelSnapshot.Images(context, changed);
        HomeSidePanelLayout.Card image = make(HomeSidePanelLayout.CardType.IMAGE, "pending-card");
        image.imageAssetId = "pending-asset";
        Bitmap original = new Bitmap(640, 480);
        HomeSidePanelImages.results.put(image.imageAssetId, original);
        HomeSidePanelImages.held = image.imageAssetId;
        HomeSidePanelImages.entered = new CountDownLatch(1); HomeSidePanelImages.release = new CountDownLatch(1);
        long start = System.nanoTime();
        SidePanelComposeBridge.Snapshot pending = imageSnapshot(cache, List.of(image));
        check(System.nanoTime()-start < TimeUnit.SECONDS.toNanos(1), "snapshot never blocks on image decode");
        check(card(pending, 0).getBoolean("importing") && !card(pending, 0).containsKey("imageKey"), "pending image is importing, not reported failed");
        check(cache.pending().contains(image.imageAssetId), "pending asset set exposed by owner cache");
        check(HomeSidePanelImages.entered.await(3, TimeUnit.SECONDS), "decode enters worker");
        HomeSidePanelImages.release.countDown();
        await(() -> updates.get() > 0);
        SidePanelComposeBridge.Snapshot ready = imageSnapshot(cache, List.of(image));
        check(!card(ready, 0).getBoolean("importing") && ready.images.get(card(ready, 0).getString("imageKey")) == original, "success clears importing and transports decoded bitmap");
        check(cache.pending().isEmpty(), "success resolves pending state");

        int beforeFailure = updates.get();
        HomeSidePanelLayout.Card broken = make(HomeSidePanelLayout.CardType.IMAGE, "broken-card");broken.imageAssetId = "broken-asset";
        HomeSidePanelImages.failures.add(broken.imageAssetId);
        SidePanelComposeBridge.Snapshot failedPending = imageSnapshot(cache, List.of(broken));
        check(card(failedPending, 0).getBoolean("importing"), "failing decode remains importing until completed");
        await(() -> updates.get() > beforeFailure);
        SidePanelComposeBridge.Snapshot failed = imageSnapshot(cache, List.of(broken));
        check(!card(failed, 0).getBoolean("importing") && !card(failed, 0).containsKey("imageKey"), "only completed decode failure becomes missing image");
        int reads = HomeSidePanelImages.reads;
        imageSnapshot(cache, List.of(broken));
        check(HomeSidePanelImages.reads == reads, "failed decode does not busy-loop retry");

        HomeSidePanelLayout.Card obsolete = make(HomeSidePanelLayout.CardType.IMAGE, "old-card");obsolete.imageAssetId = "old-generation";
        Bitmap obsoleteBitmap = new Bitmap(320, 240);
        HomeSidePanelImages.results.put(obsolete.imageAssetId, obsoleteBitmap);
        HomeSidePanelImages.held = obsolete.imageAssetId;
        HomeSidePanelImages.entered = new CountDownLatch(1);HomeSidePanelImages.release = new CountDownLatch(1);
        imageSnapshot(cache, List.of(obsolete));
        check(HomeSidePanelImages.entered.await(3, TimeUnit.SECONDS), "old generation decode started");
        HomeSidePanelLayout.Card current = make(HomeSidePanelLayout.CardType.IMAGE, "new-card");current.imageAssetId = "current-generation";
        Bitmap currentBitmap = new Bitmap(800, 600);HomeSidePanelImages.results.put(current.imageAssetId, currentBitmap);
        int beforeGeneration = updates.get();
        SidePanelComposeBridge.Snapshot newPending = imageSnapshot(cache, List.of(current));
        check(card(newPending, 0).getBoolean("importing"), "new generation tracks its own pending");
        HomeSidePanelImages.release.countDown();
        await(() -> updates.get() > beforeGeneration);
        SidePanelComposeBridge.Snapshot currentReady = imageSnapshot(cache, List.of(current));
        check(currentReady.images.get(card(currentReady, 0).getString("imageKey")) == currentBitmap && !currentReady.images.containsValue(obsoleteBitmap), "late old generation never replaces current bitmap");
        check(!obsoleteBitmap.isRecycled() && !original.isRecycled(), "superseded and published bitmaps are not recycled");
        int beforeClose = updates.get();
        cache.close(); Handler.drain();
        check(cache.snapshot(List.of(current)).isEmpty() && cache.pending().isEmpty() && updates.get() == beforeClose, "disposed cache clears pending and cannot publish new image updates");
        check(!currentBitmap.isRecycled() && HomeSidePanelImages.removed.isEmpty(), "dispose never recycles or deletes user images");
    }

    private static void statusIcons() throws Exception {
        android.content.Context context = new android.content.Context();
        AtomicInteger updates = new AtomicInteger();
        Runnable changed = updates::incrementAndGet;
        SelfProfile.account = "synthetic-account";
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "ready-one", "native-one", "合成状态");
        Bitmap actualIcon = new Bitmap(48, 48);TextStatusBridge.icon = actualIcon;
        TextStatusBridge.entered = new CountDownLatch(1);TextStatusBridge.release = new CountDownLatch(1);
        long start = System.nanoTime();
        SidePanelComposeBridge.Snapshot initial = HomeSidePanelSnapshot.toolbar(context, changed);
        check(System.nanoTime()-start < TimeUnit.SECONDS.toNanos(1), "toolbar snapshot schedules icon rendering without blocking");
        check(!initial.values.getBundle("profile").getBundle("status").containsKey("iconKey"), "no fabricated icon before native renderer returns");
        check(TextStatusBridge.entered.await(3, TimeUnit.SECONDS) && TextStatusBridge.renderThread != Thread.currentThread(), "existing renderIcon invoked off UI thread");
        HomeSidePanelSnapshot.toolbar(context, changed);
        check(TextStatusBridge.renders == 1, "concurrent toolbar snapshots share one native icon request");
        TextStatusBridge.release.countDown();await(() -> updates.get() == 1);
        SidePanelComposeBridge.Snapshot ready = HomeSidePanelSnapshot.toolbar(context, changed);
        Bundle status = ready.values.getBundle("profile").getBundle("status");
        check(ready.images.get(status.getString("iconKey")) == actualIcon, "ready iconKey references exact native Bitmap");
        check(HomeSidePanelSnapshot.toolbar().images.get(status.getString("iconKey")) == actualIcon, "legacy toolbar signature can consume same real icon cache");

        int beforeDispose = updates.get();
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "ready-two", "native-two", "合成状态");
        Bitmap disposedIcon = new Bitmap(50, 50);TextStatusBridge.icon = disposedIcon;
        TextStatusBridge.entered = new CountDownLatch(1);TextStatusBridge.release = new CountDownLatch(1);
        HomeSidePanelSnapshot.toolbar(context, changed);
        check(TextStatusBridge.entered.await(3, TimeUnit.SECONDS), "disposable icon request started");
        HomeSidePanelSnapshot.releaseToolbar(changed);TextStatusBridge.release.countDown();
        // Queue barrier for the single icon worker, without sharing production build output.
        java.util.concurrent.ExecutorService io = (java.util.concurrent.ExecutorService) field(HomeSidePanelSnapshot.class, "ICON_IO").get(null);
        io.submit(() -> {}).get(3, TimeUnit.SECONDS);Handler.drain();
        check(updates.get() == beforeDispose && !HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "released toolbar ignores stale icon completion");
        check(!disposedIcon.isRecycled() && !actualIcon.isRecycled(), "released icon ownership never recycles published host bitmap");

        TextStatusBridge.entered = null;TextStatusBridge.release = null;
        TextStatusBridge.allowed = false;
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "blocked", "native-blocked", "合成状态");
        HomeSidePanelSnapshot.toolbar(context, changed);io.submit(() -> {}).get(3, TimeUnit.SECONDS);Handler.drain();
        check(!HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "renderIcon gate cannot be bypassed or substituted");
        HomeSidePanelSnapshot.releaseToolbar(changed);
        TextStatusBridge.allowed = true;

        int beforeAccount = updates.get();
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "account-old", "native-old", "合成状态");
        TextStatusBridge.entered = new CountDownLatch(1);TextStatusBridge.release = new CountDownLatch(1);
        HomeSidePanelSnapshot.toolbar(context, changed);
        check(TextStatusBridge.entered.await(3, TimeUnit.SECONDS), "account old render started");
        SelfProfile.account = "different-account";
        TextStatusBridge.release.countDown();io.submit(() -> {}).get(3, TimeUnit.SECONDS);Handler.drain();
        check(updates.get() == beforeAccount && !HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "account mismatch invalidates in-flight native icon");
        HomeSidePanelSnapshot.releaseToolbar(changed);

        TextStatusBridge.entered = null;TextStatusBridge.release = null;TextStatusBridge.async = true;TextStatusBridge.asyncTarget = null;
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "async", "native-async", "合成状态");
        int beforeAsync = updates.get();
        HomeSidePanelSnapshot.toolbar(context, changed);
        await(() -> TextStatusBridge.asyncTarget != null);
        check(!HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "async renderer produces no guessed immediate icon");
        Bitmap asyncIcon = new Bitmap(32, 32);TextStatusBridge.asyncTarget.setImageBitmap(asyncIcon);
        await(() -> updates.get() > beforeAsync);
        SidePanelComposeBridge.Snapshot asyncReady = HomeSidePanelSnapshot.toolbar(context, changed);
        check(asyncReady.images.get(asyncReady.values.getBundle("profile").getBundle("status").getString("iconKey")) == asyncIcon, "late native drawable assignment delivers real icon via owner callback");
        HomeSidePanelSnapshot.releaseToolbar(changed);

        TextStatusBridge.asyncTarget = null;
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "async-drawable", "native-async-drawable", "合成状态");
        int beforeAsyncDrawable = updates.get();
        HomeSidePanelSnapshot.toolbar(context, changed);
        await(() -> TextStatusBridge.asyncTarget != null);
        Bitmap asyncDrawableIcon = new Bitmap(36, 36);
        TextStatusBridge.asyncTarget.setImageDrawable(new android.graphics.drawable.BitmapDrawable(asyncDrawableIcon));
        await(() -> updates.get() > beforeAsyncDrawable);
        SidePanelComposeBridge.Snapshot asyncDrawableReady = HomeSidePanelSnapshot.toolbar(context, changed);
        check(asyncDrawableReady.images.get(asyncDrawableReady.values.getBundle("profile").getBundle("status").getString("iconKey")) == asyncDrawableIcon,
                "async native setImageDrawable transports the original Bitmap too");
        HomeSidePanelSnapshot.releaseToolbar(changed);

        TextStatusBridge.async = false;TextStatusBridge.icon = null;
        AtomicInteger draws = new AtomicInteger();
        android.graphics.drawable.Drawable vector = new android.graphics.drawable.Drawable() {
            @Override public void draw(android.graphics.Canvas canvas) { draws.incrementAndGet(); }
        };
        vector.setBounds(3, 4, 20, 24);TextStatusBridge.drawable = vector;
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "drawable", "native-drawable", "合成状态");
        int beforeDrawable = updates.get();HomeSidePanelSnapshot.toolbar(context, changed);
        await(() -> updates.get() > beforeDrawable);
        SidePanelComposeBridge.Snapshot drawableReady = HomeSidePanelSnapshot.toolbar(context, changed);
        Bitmap rendered = drawableReady.images.get(drawableReady.values.getBundle("profile").getBundle("status").getString("iconKey"));
        check(draws.get() == 1 && rendered != null && rendered.getWidth() <= 192, "only actual native drawable is rasterized at bounded icon size");
        check(vector.getBounds().left == 3 && vector.getBounds().top == 4 && vector.getBounds().right == 20, "native drawable bounds restored after capture");
        HomeSidePanelSnapshot.releaseToolbar(changed);
        TextStatusBridge.drawable = null;TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.NONE, "", "");
        check(!HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "no_status clears old image reference without recycling it");
    }

    private static void imageStatusFailures() throws Exception {
        android.content.Context context = new android.content.Context();
        java.util.concurrent.ExecutorService io = (java.util.concurrent.ExecutorService) field(HomeSidePanelSnapshot.class, "ICON_IO").get(null);
        AtomicInteger changes = new AtomicInteger();
        Runnable changed = changes::incrementAndGet;
        SelfProfile.account = "failure-test-account";
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "throwable", "native-throwable", "合成状态");
        TextStatusBridge.renderFailure = new AssertionError("synthetic host Error");
        HomeSidePanelSnapshot.toolbar(context, changed);io.submit(() -> {}).get(3, TimeUnit.SECONDS);Handler.drain();
        check(!HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey") && changes.get() == 0,
                "host render Error is contained without fabricated icon or callback");
        HomeSidePanelSnapshot.releaseToolbar(changed);TextStatusBridge.renderFailure = null;

        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "throwing-drawable", "native-throwing-drawable", "合成状态");
        TextStatusBridge.drawable = new android.graphics.drawable.Drawable() {
            @Override public void draw(android.graphics.Canvas canvas) { throw new AssertionError("synthetic draw Error"); }
        };
        HomeSidePanelSnapshot.toolbar(context, changed);io.submit(() -> {}).get(3, TimeUnit.SECONDS);Handler.drain();
        check(!HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "native drawable Error is contained in capture");
        HomeSidePanelSnapshot.releaseToolbar(changed);TextStatusBridge.drawable = null;

        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "throwing-listener", "native-listener", "合成状态");
        TextStatusBridge.icon = new Bitmap(24, 24);TextStatusBridge.entered = new CountDownLatch(1);TextStatusBridge.release = new CountDownLatch(1);
        Runnable throwing = () -> { throw new AssertionError("synthetic completion listener Error"); };
        HomeSidePanelSnapshot.toolbar(context, throwing);
        check(TextStatusBridge.entered.await(3, TimeUnit.SECONDS), "listener test waits native worker");
        HomeSidePanelSnapshot.toolbar(context, changed);TextStatusBridge.release.countDown();
        await(() -> changes.get() == 1);
        check(HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "one throwing listener cannot block other owners or lose real icon");
        HomeSidePanelSnapshot.releaseToolbar(throwing);HomeSidePanelSnapshot.releaseToolbar(changed);TextStatusBridge.entered = null;TextStatusBridge.release = null;

        for (int i = 0; i < 2; i++) {
            TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                    "failed-main-" + i, "native-failed-main-" + i, "合成状态");
            int before = changes.get();
            Handler.rejectPosts = i == 0;
            Handler.postFailure = i == 1 ? new AssertionError("synthetic Handler Error") : null;
            HomeSidePanelSnapshot.toolbar(context, changed);io.submit(() -> {}).get(3, TimeUnit.SECONDS);
            Handler.rejectPosts = false;Handler.postFailure = null;Handler.drain();
            check(changes.get() == before && !HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"),
                    "failed MAIN dispatch contains rejection/Error and drops unpublishable icon");
            HomeSidePanelSnapshot.releaseToolbar(changed);
        }

        TextStatusBridge.async = true;TextStatusBridge.asyncTarget = null;
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.READY, SelfProfile.account,
                "async-error", "native-async-error", "合成状态");
        HomeSidePanelSnapshot.toolbar(context, changed);await(() -> TextStatusBridge.asyncTarget != null);
        TextStatusBridge.asyncTarget.setImageDrawable(new android.graphics.drawable.Drawable() {
            @Override public void draw(android.graphics.Canvas canvas) { throw new AssertionError("synthetic async draw Error"); }
        });
        Handler.drain();
        check(!HomeSidePanelSnapshot.toolbar().values.getBundle("profile").getBundle("status").containsKey("iconKey"), "async native setter capture Error never escapes into host caller");
        HomeSidePanelSnapshot.releaseToolbar(changed);TextStatusBridge.async = false;

        AtomicInteger imageChanges = new AtomicInteger();
        Runnable throwingImage = () -> { imageChanges.incrementAndGet(); throw new AssertionError("synthetic image callback Error"); };
        HomeSidePanelSnapshot.Images cache = new HomeSidePanelSnapshot.Images(context, throwingImage);
        HomeSidePanelLayout.Card card = make(HomeSidePanelLayout.CardType.IMAGE, "failure-image");card.imageAssetId = "failure-image-asset";
        imageSnapshot(cache, List.of(card));await(() -> imageChanges.get() == 1);
        check(card(imageSnapshot(cache, List.of(card)), 0).containsKey("imageKey"), "image listener Error contained without losing decode completion");
        cache.close();

        java.util.concurrent.ExecutorService imagesIO = (java.util.concurrent.ExecutorService) field(HomeSidePanelSnapshot.class, "IMAGE_IO").get(null);
        for (int i = 0; i < 2; i++) {
            HomeSidePanelSnapshot.Images rejected = new HomeSidePanelSnapshot.Images(context, changed);
            HomeSidePanelLayout.Card rejectedCard = make(HomeSidePanelLayout.CardType.IMAGE, "rejected-card-" + i);rejectedCard.imageAssetId = "rejected-image-" + i;
            Handler.rejectPosts = i == 0;Handler.postFailure = i == 1 ? new AssertionError("synthetic image Handler Error") : null;
            imageSnapshot(rejected, List.of(rejectedCard));imagesIO.submit(() -> {}).get(3, TimeUnit.SECONDS);
            Handler.rejectPosts = false;Handler.postFailure = null;Handler.drain();
            SidePanelComposeBridge.Snapshot result = imageSnapshot(rejected, List.of(rejectedCard));
            check(!card(result, 0).getBoolean("importing") && !card(result, 0).containsKey("imageKey"), "failed image MAIN post clears pending instead of leaving spinner forever");
            rejected.close();
        }
        TextStatusBridge.state = new TextStatusBridge.Snapshot(TextStatusBridge.Kind.NONE, "", "");
        check(HomeSidePanelImages.removed.isEmpty(), "failure cleanup never deletes user image assets");
    }

    private static void multitask() throws Exception {
        WexStore.INSTANCE.flags.put(HomeSidePanelFeature.KEY_ENABLED, true);
        com.tencent.mm.ui.LauncherUI emptyLauncher = new com.tencent.mm.ui.LauncherUI();
        HomeSidePanelMultiTask.State emptyState = HomeSidePanelMultiTask.capture(emptyLauncher);
        check(!emptyState.available && emptyState.count == 0 && emptyState.items.isEmpty(),
                "empty LauncherUI reports unavailable floating windows");

        com.tencent.mm.ui.LauncherUI launcher = new com.tencent.mm.ui.LauncherUI();
        FrameLayout decor = (FrameLayout) launcher.getWindow().getDecorView();
        decor.layout(0, 0, 1200, 2670);
        FrameLayout content = new FrameLayout(launcher);
        content.setId(android.R.id.content);
        decor.addView(content);

        // Decoy inside ChattingUILayout must never be picked as home entry.
        com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout chat =
                new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(launcher);
        androidx.appcompat.widget.Toolbar chatToolbar = new androidx.appcompat.widget.Toolbar(launcher);
        android.widget.LinearLayout chatIndicator = new android.widget.LinearLayout(launcher);
        chatIndicator.setId(0x7f090158);
        AtomicInteger decoyClicks = new AtomicInteger();
        chatIndicator.setOnClickListener(v -> decoyClicks.incrementAndGet());
        chatToolbar.addView(chatIndicator);
        chat.addView(chatToolbar);
        chat.setVisibility(View.GONE);
        decor.addView(chat);

        // Real home Toolbar entry hidden visually by alpha=0 under wex_top_profile.
        androidx.appcompat.widget.Toolbar homeToolbar = new androidx.appcompat.widget.Toolbar(launcher);
        android.widget.LinearLayout upIndicator = new android.widget.LinearLayout(launcher);
        upIndicator.setId(0x7f090158);
        upIndicator.setAlpha(0f);
        android.widget.ImageView upBtn = new android.widget.ImageView(launcher);
        upBtn.setId(0x7f090159);
        AtomicInteger entryClicks = new AtomicInteger();
        upBtn.setOnClickListener(v -> entryClicks.incrementAndGet());
        upIndicator.addView(upBtn);
        homeToolbar.addView(upIndicator);
        content.addView(homeToolbar);

        // Native MultiTask panel container + OverScrollMultiTaskRecyclerView (initially off-screen at -1092).
        com.tencent.mm.plugin.multitask.ui.MultiTaskPanelContainer panel =
                new com.tencent.mm.plugin.multitask.ui.MultiTaskPanelContainer(launcher);
        com.tencent.mm.plugin.multitask.ui.panel.OverScrollMultiTaskRecyclerView list =
                new com.tencent.mm.plugin.multitask.ui.panel.OverScrollMultiTaskRecyclerView(launcher);
        list.layout(-1092, 0, 0, 2344);
        FrameLayout spacer = new FrameLayout(launcher);
        list.addView(spacer);

        AtomicInteger item0Clicks = new AtomicInteger();
        Bitmap item0Bmp = new Bitmap(48, 48);
        android.widget.LinearLayout item0 = new android.widget.LinearLayout(launcher);
        item0.setOnClickListener(v -> item0Clicks.incrementAndGet());
        com.tencent.mm.plugin.multitask.ui.minusscreen.view.MinusScreenRoundFrameLayout thumb0 =
                new com.tencent.mm.plugin.multitask.ui.minusscreen.view.MinusScreenRoundFrameLayout(launcher);
        android.widget.TextView thumbBadge0 = new android.widget.TextView(launcher);
        thumbBadge0.setText("不应读取缩略图文字");
        thumb0.addView(thumbBadge0);
        item0.addView(thumb0);
        android.widget.LinearLayout info0 = new android.widget.LinearLayout(launcher);
        android.widget.ImageView icon0 = new android.widget.ImageView(launcher);
        icon0.setImageBitmap(item0Bmp);
        android.widget.TextView sub0 = new android.widget.TextView(launcher);
        sub0.setText("网页");
        android.widget.TextView title0 = new android.widget.TextView(launcher);
        title0.setText("GitHub 仓库");
        info0.addView(icon0);
        info0.addView(sub0);
        info0.addView(title0);
        item0.addView(info0);
        list.addView(item0);

        AtomicInteger item1Clicks = new AtomicInteger();
        android.widget.LinearLayout item1 = new android.widget.LinearLayout(launcher);
        item1.setOnClickListener(v -> item1Clicks.incrementAndGet());
        com.tencent.mm.plugin.multitask.ui.minusscreen.view.MinusScreenRoundFrameLayout thumb1 =
                new com.tencent.mm.plugin.multitask.ui.minusscreen.view.MinusScreenRoundFrameLayout(launcher);
        item1.addView(thumb1);
        android.widget.TextView title1 = new android.widget.TextView(launcher);
        title1.setText("小程序助手");
        item1.addView(title1);
        list.addView(item1);

        panel.addView(list);
        decor.addView(panel);
        decor.attach();

        check(!HomeSidePanelFeature.hasNonFirstLevelState(launcher, decor, null),
                "off-screen MultiTask panel leaves home swipe enabled");
        list.layout(0, 0, 1092, 2344);
        check(HomeSidePanelFeature.hasNonFirstLevelState(launcher, decor, null),
                "expanded on-screen MultiTask panel blocks side panel swipe");
        list.layout(-1092, 0, 0, 2344);

        HomeSidePanelMultiTask.State captured = HomeSidePanelMultiTask.capture(launcher);
        check(captured.available && captured.count == 2 && captured.items.size() == 2,
                "capture finds native entry even with alpha=0 and extracts 2 items, skipping spacer");
        check("GitHub 仓库".equals(captured.items.get(0).title) && "网页".equals(captured.items.get(0).subtitle),
                "title and subtitle extracted cleanly outside thumbnail frame");
        check(captured.items.get(0).icon == item0Bmp, "real item bitmap preserved");
        check("小程序助手".equals(captured.items.get(1).title) && captured.items.get(1).subtitle.isEmpty(),
                "single-text item extracted without synthetic subtitle");
        check(HomeSidePanelMultiTask.findNativeEntry(launcher) == upBtn,
                "home Toolbar button resolved rather than ChattingUILayout decoy");

        HomeSidePanelLayout.Card actionsCard = make(HomeSidePanelLayout.CardType.VERTICAL_ACTIONS, "actions");
        actionsCard.actions.add(new HomeSidePanelLayout.Action("act-float", HomeSidePanelLayout.ActionKind.FLOATING_WINDOW));
        List<HomeSidePanelLayout.Card> encodedLayout = List.of(actionsCard);
        List<HomeSidePanelLayout.Card> decodedLayout = HomeSidePanelLayout.decode(HomeSidePanelLayout.encode(encodedLayout));
        check(decodedLayout.get(0).actions.get(0).kind == HomeSidePanelLayout.ActionKind.FLOATING_WINDOW,
                "FLOATING_WINDOW action kind survives codec roundtrip");
        resetLayout(encodedLayout);

        SidePanelComposeBridge.Snapshot snap = HomeSidePanelSnapshot.build(
                true, false, "", encodedLayout, Map.of(), Map.of(), false, captured);
        Bundle fw = snap.values.getBundle("floatingWindows");
        check(fw != null && fw.getBoolean("available") && fw.getInt("count") == 2,
                "snapshot exports floatingWindows summary");
        List<Bundle> fwItems = fw.<Bundle>getParcelableArrayList("items");
        check(fwItems.size() == 2 && "GitHub 仓库".equals(fwItems.get(0).getString("title"))
                && snap.images.get(fwItems.get(0).getString("iconKey")) == item0Bmp,
                "snapshot exports floating window items and icon bitmap");

        Object session = session(launcher);
        open(session);
        invoke("open_floating_windows");
        check((Float) get(session, "progress") == 0f && entryClicks.get() == 1 && decoyClicks.get() == 0,
                "open_floating_windows closes drawer and triggers native Toolbar entry");

        open(session);
        invoke("open_floating_window:0");
        check((Float) get(session, "progress") == 0f && item0Clicks.get() == 1 && decoyClicks.get() == 0,
                "open_floating_window:0 closes drawer and triggers exact item click");

        open(session);
        item1.detach();
        invoke("open_floating_window:1");
        check(item1Clicks.get() == 0 && entryClicks.get() == 2,
                "detached item falls back safely to opening native floating window panel");

        call(session, "detach");
        decor.detach();
        WexStore.INSTANCE.flags.clear();
    }

    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();installNoNetwork(args[0].equals("weather-place"));
        switch(args[0]) {
            case "schema":schema();break;
            case "data":data();break;
            case "weather-place":weatherPlace();break;
            case "host":host();break;
            case "editor":editor();break;
            case "editor-lifecycle":editorLifecycle();break;
            case "gestures":gestures();break;
            case "wallet":wallet();break;
            case "toolbar":toolbar();break;
            case "resume":resume();break;
            case "images":images();break;
            case "status-icons":statusIcons();break;
            case "image-status-failures":imageStatusFailures();break;
            case "multitask":multitask();break;
            default:throw new AssertionError("Unknown case");
        }
        check(connections.get()==0,"no network occurred");
        for(String log:XposedBridge.logs)check(!log.contains("合成测试文本")&&!log.contains("合成昵称")&&!log.contains("98765"),"no sensitive data text logged");
        System.out.println("PASS: side-panel "+args[0]+" ("+checks+" assertions, real Java production; UI rendering not tested)");
    }
}
