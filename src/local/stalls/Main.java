package local.stalls;

import android.app.Activity;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.HttpURLConnection;
import java.net.URL;
import org.chromium.support_lib_boundary.*;

public class Main extends Activity {
  static final String HOME = "https://www.facebook.com/marketplace/";
  FrameLayout root; WebView web; View full; WebChromeClient.CustomViewCallback fullDone;
  ValueCallback<Uri[]> picking; String script;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    root = new FrameLayout(this); setContentView(root);
    boolean night = (getResources().getConfiguration().uiMode & 0x30) == 0x20;
    root.setBackgroundColor(night ? 0xFF121212 : Color.WHITE);
    int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
    getWindow().getInsetsController().setSystemBarsAppearance(night ? 0 : light, light);
    root.setOnApplyWindowInsetsListener((v, in) -> {   // keep the page clear of the bars, cutout and keyboard
      android.graphics.Insets p = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
      v.setPadding(p.left, p.top, p.right, p.bottom); return WindowInsets.CONSUMED;
    });
    getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
    if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
    try (InputStream in = getAssets().open("page.js")) { script = new String(in.readAllBytes(), "UTF-8"); }
    catch (IOException e) { throw new RuntimeException(e); }
    ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest r) { return filter(r); }
    });
    switchMode(getIntent());
    script = script.replace("/*HIGHLIGHT*/false", String.valueOf(highlight));
    recall();
    if (guard == null) { guard = new FutureTask<>(() -> new Guard(getApplicationContext().getAssets())); new Thread(guard).start(); }
    // Requests that go through a service worker skip shouldInterceptRequest, and with it the picture check
    ServiceWorkerController.getInstance().getServiceWorkerWebSettings().setBlockNetworkLoads(true);
    web = new WebView(this);
    root.addView(web, new FrameLayout.LayoutParams(-1, -1));
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setGeolocationEnabled(false);
    s.setAlgorithmicDarkeningAllowed(true);   // Facebook's mobile site has no dark mode of its own
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    s.setMediaPlaybackRequiresUserGesture(false);
    // Plain mobile-Chrome identity: leaves out the phone model, Android build and the WebView marker
    String ua = s.getUserAgentString(); int i = ua.indexOf("Chrome/");
    String major = i < 0 ? "140" : ua.substring(i + 7).split("[. ]")[0];
    agent = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/" + major + ".0.0.0 Mobile Safari/537.36";
    s.setUserAgentString(agent);
    CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
    web.setWebViewClient(new Client());
    web.setWebChromeClient(new Chrome());
    web.addJavascriptInterface(new Object() {   // the only thing the page can call: "check this picture"
      @JavascriptInterface public void check(String url, boolean urgent) {
        Uri u = Uri.parse(String.valueOf(url));
        if ("https".equals(u.getScheme()) && under(u.getHost(), "fbcdn.net", "fbsbx.com")) examine(url, urgent);
      }
    }, "stallsGuard");
    injectAtStart();
    // Facebook lays the page out on its server for the size in this cookie; without it the first visit is too narrow
    CookieManager jar = CookieManager.getInstance(); String had = jar.getCookie("https://www.facebook.com/");
    if (had == null || !had.contains("vpd=")) {
      android.util.DisplayMetrics d = getResources().getDisplayMetrics();
      jar.setCookie("https://www.facebook.com/", "vpd=v1%3B" + (int) (d.heightPixels / d.density) + "x" + (int) (d.widthPixels / d.density) + "x" + d.density + "; Domain=.facebook.com; Path=/; Secure");
    }
    if (b == null || web.restoreState(b) == null) web.loadUrl(HOME);
  }

  /** What androidx.webkit's addDocumentStartJavaScript does, without bundling the library. */
  void injectAtStart() {
    try {
      Method m = Class.forName("org.chromium.support_lib_glue.SupportLibReflectionUtil", false, WebView.getWebViewClassLoader())
          .getDeclaredMethod("createWebViewProviderFactory");
      WebViewProviderFactoryBoundaryInterface f = proxy(WebViewProviderFactoryBoundaryInterface.class, (InvocationHandler) m.invoke(null));
      proxy(WebViewProviderBoundaryInterface.class, f.createWebView(web)).addDocumentStartJavaScript(script, new String[]{"*"});
    } catch (Exception e) { throw new RuntimeException("This WebView can't run the page filter", e); }
  }
  static <T> T proxy(Class<T> c, InvocationHandler h) { return c.cast(Proxy.newProxyInstance(Main.class.getClassLoader(), new Class<?>[]{c}, h)); }

  static boolean under(String host, String... domains) {
    if (host == null) return false;
    host = host.toLowerCase(Locale.ROOT);
    for (String d : domains) if (host.equals(d) || host.endsWith("." + d)) return true;
    return false;
  }

  /** The only pages this app opens: Marketplace, chats with sellers, and signing in. */
  static boolean page(Uri u) {
    if (!"https".equals(u.getScheme()) || !under(u.getHost(), "facebook.com")) return false;
    String p = u.getPath() == null || u.getPath().isEmpty() ? "/" : u.getPath();
    if (p.equals("/")) {   // the login form while signed out, the news feed afterwards
      String c = android.webkit.CookieManager.getInstance().getCookie("https://www.facebook.com/");
      return c == null || !c.contains("c_user=");
    }
    return p.matches("/(marketplace|login|unified|checkpoint|two_step_verification|two_factor|recover|privacy/consent|cookie|messages/(e2ee/)?t)(/.*|\\.php.*)?") || p.startsWith("/login") || p.startsWith("/auth_platform");
  }

  static FutureTask<Guard> guard;

  /** Highlight mode: flagged pictures are shown with a red outline instead of hidden. Switched by long-pressing the app icon (res/xml/shortcuts.xml). */
  static volatile boolean highlight;
  boolean switchMode(Intent i) {
    android.content.SharedPreferences p = getSharedPreferences("stalls", 0); boolean was = highlight;
    String a = i == null ? null : i.getAction();
    if ("local.stalls.HIGHLIGHT".equals(a) || "local.stalls.HIDE".equals(a)) p.edit().putBoolean("highlight", a.endsWith("HIGHLIGHT")).apply();
    highlight = p.getBoolean("highlight", false);
    if (was != highlight) ready.evictAll();
    return was != highlight;
  }
  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); if (switchMode(i)) recreate(); }

  /** Results are kept between launches, so a picture is only ever examined once. Change the name when the models or limits change. */
  File memory() { return new File(getCacheDir(), (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 ? "verdicts-debug3" : "verdicts-4"); }
  void recall() {
    if (!verdicts.isEmpty()) return;
    try (BufferedReader in = new BufferedReader(new FileReader(memory()))) {
      for (String l; (l = in.readLine()) != null; ) { int i = l.indexOf('\t'); if (i > 0) verdicts.put(l.substring(0, i), l.substring(i + 1)); }
    } catch (IOException e) {}
  }
  void remember() {
    StringBuilder s = new StringBuilder();
    synchronized (verdicts) { for (Map.Entry<String, String> e : verdicts.entrySet()) s.append(e.getKey()).append('\t').append(e.getValue()).append('\n'); }
    File f = memory(), n = new File(f.getPath() + ".new");
    try (FileWriter o = new FileWriter(n)) { o.write(s.toString()); } catch (IOException e) { return; }
    n.renameTo(f);
  }
  static final Semaphore slots = new Semaphore(4, true);
  static final Map<String, String> verdicts = Collections.synchronizedMap(new LinkedHashMap<String, String>(256, .75f, true) {
    @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 3000; }
  });
  static String agent;
  /** One picture to check. What's on screen goes first, then in the order asked. */
  static class Job implements Runnable, Comparable<Job> {
    static final java.util.concurrent.atomic.AtomicLong count = new java.util.concurrent.atomic.AtomicLong();
    final Runnable work; final boolean urgent; final long n = count.incrementAndGet();
    Job(Runnable w, boolean u) { work = w; urgent = u; }
    public void run() { work.run(); }
    public int compareTo(Job o) { return urgent != o.urgent ? (urgent ? -1 : 1) : Long.compare(n, o.n); }
  }
  static final ThreadPoolExecutor pool = new ThreadPoolExecutor(6, 6, 1, TimeUnit.MINUTES, new PriorityBlockingQueue<>());
  /** Checked pictures, ready to hand to the page (blocked ones are already the blank marker). */
  static final android.util.LruCache<String, byte[]> ready = new android.util.LruCache<String, byte[]>(48 << 20) {
    @Override protected int sizeOf(String k, byte[] v) { return v.length; }
  };
  static final Map<String, Job> working = new HashMap<>();

  /** Check a picture (once) and tell the page the result. Pages show nothing that hasn't been reported as fine here. */
  void examine(String url, boolean urgent) {
    if (ready.get(url) != null) { tell(url); return; }
    synchronized (working) {
      Job old = working.get(url);
      if (old != null && (old.urgent || !urgent || !pool.remove(old))) return;   // already queued well enough, or running
      Job j = new Job(() -> {
        try { ready.put(url, picture(Uri.parse(url))); } finally { synchronized (working) { working.remove(url); } }
        tell(url);
      }, urgent);
      working.put(url, j); pool.execute(j);
    }
  }
  void tell(String url) {
    String v = verdicts.get(Uri.parse(url).getPath());   // "" = fine, a reason = blocked, null = could not be checked
    String js = "window.__stallsReady && __stallsReady(" + org.json.JSONObject.quote(url) + "," + (v == null ? "null" : v.isEmpty() ? "true" : "false") + "," + org.json.JSONObject.quote(v == null ? "" : v) + ")";
    runOnUiThread(() -> { if (web != null) web.evaluateJavascript(js, null); });
  }

  /** Never waits: WebView holds back every picture while one is pending. The page gets a blank 3x9 one now and is told when the real one has passed. */
  WebResourceResponse serve(WebResourceRequest r, Uri u) {
    String url = u.toString().replaceFirst("[?&]mk=\\d+$", "");   // page.js adds mk= to ask again
    byte[] d = ready.get(url);
    examine(url, false);
    if (d != null) return reply(r, 200, "image/jpeg", d);   // Chromium looks at the bytes for the real type
    WebResourceResponse w = reply(r, 200, "image/png", blank(9));
    w.getResponseHeaders().put("Cache-Control", "no-store"); return w;
  }

  /** Allow only what Facebook needs to work; null lets the request through untouched. */
  WebResourceResponse filter(WebResourceRequest r) {
    Uri u = r.getUrl(); String sch = u.getScheme(), h = u.getHost(), p = u.getPath() == null ? "" : u.getPath();
    if ("data".equals(sch) || "blob".equals(sch) || "about".equals(sch)) return null;
    boolean ok = "https".equals(sch) && (under(h, "facebook.com", "fbcdn.net", "fbsbx.com")
        || (under(h, "google.com", "gstatic.com", "recaptcha.net") && p.startsWith("/recaptcha/")));   // login captcha
    if (!ok) return reply(r, 403, "text/plain", new byte[0]);
    if (p.equals("/sw") || p.startsWith("/sw/")) return reply(r, 403, "text/plain", new byte[0]);   // no service workers
    if (p.startsWith("/ajax/bz") || p.startsWith("/ajax/bnzai") || p.startsWith("/ajax/qm") || p.contains("logging_client_events") || p.equals("/tr") || p.startsWith("/tr/"))
      return reply(r, 200, "text/plain", new byte[0]);
    if (under(h, "fbcdn.net", "fbsbx.com") && !p.startsWith("/rsrc.php")) {
      String low = p.toLowerCase(Locale.ROOT), acc = String.valueOf(r.getRequestHeaders().get("Accept"));
      if (low.matches(".*\\.(mp4|webm|m4v|mov|mpd)$") || h.startsWith("video")) return reply(r, 403, "text/plain", new byte[0]);   // can't be checked
      if (low.matches(".*\\.(jpe?g|png|webp|gif|avif|heic|kf)$") || acc.startsWith("image/")) serve(r, u);
    }
    return null;
  }
  static WebResourceResponse reply(WebResourceRequest r, int code, String type, byte[] body) {
    Map<String, String> head = new HashMap<>();
    String origin = r.getRequestHeaders().get("Origin");
    head.put("Access-Control-Allow-Origin", origin == null ? "https://www.facebook.com" : origin);
    head.put("Access-Control-Allow-Credentials", "true");
    head.put("Access-Control-Allow-Headers", "content-type");
    head.put("Cross-Origin-Resource-Policy", "cross-origin");
    if (type.startsWith("image/")) head.put("Cache-Control", "private, max-age=86400");
    return new WebResourceResponse(type, type.startsWith("text/") ? "utf-8" : null, code, code == 200 ? "OK" : "Blocked", head, new ByteArrayInputStream(body));
  }

  /** Fetch a picture, check it, and only then hand it to the page. Blocked ones become a blank 3x7 image that page.js recognises. */
  byte[] picture(Uri u) {
    try {
      String known = verdicts.get(u.getPath());
      if (known != null && !known.isEmpty() && !highlight) return blank(7);
      HttpURLConnection c = (HttpURLConnection) new URL(u.toString()).openConnection();
      c.setConnectTimeout(15000); c.setReadTimeout(20000);
      c.setRequestProperty("User-Agent", agent); c.setRequestProperty("Accept", "image/webp,image/jpeg,image/png,*/*;q=0.5");
      c.setRequestProperty("Referer", "https://www.facebook.com/");
      byte[] d; String type;
      try {
        if (c.getResponseCode() != 200) return blank(8);
        type = c.getContentType(); try (InputStream in = c.getInputStream()) { d = in.readAllBytes(); }
      } finally { c.disconnect(); }
      if (type == null || !type.startsWith("image/")) return blank(8);
      if (known == null) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (o.outWidth <= 0) return blank(8);   // unreadable: show nothing
        int m = Math.min(o.outWidth, o.outHeight); String why = null;
        if (m >= 24) {
          o.inJustDecodeBounds = false; o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, m / 400)));
          android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
          if (b == null) return blank(8);
          Guard g = guard.get(); slots.acquire();
          long t = System.nanoTime();
          Guard.Result res;
          try { res = g.check(b); } finally { slots.release(); }
          why = res.why;
          if (android.util.Log.isLoggable("guard", android.util.Log.DEBUG))   // adb shell setprop log.tag.guard DEBUG
            android.util.Log.d("guard", (why == null ? "ok" : "BLOCK " + why) + " " + res.scores + " " + o.outWidth + "px " + (System.nanoTime() - t) / 1000000 + "ms " + u.getLastPathSegment());
        }
        verdicts.put(u.getPath(), why == null ? "" : why);
        if (why != null && !highlight) return blank(7);
      }
      return d;
    } catch (Throwable e) {   // anything unexpected: show nothing rather than something unchecked
      android.util.Log.w("guard", "check failed", e); return blank(8);
    }
  }
  static byte[] blank(int height) {
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    android.graphics.Bitmap.createBitmap(3, height, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
    return o.toByteArray();
  }

  class Client extends WebViewClient {
    @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return filter(r); }
    @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
      if (!r.isForMainFrame()) return false;
      Uri u = r.getUrl(); String h = u.getHost();
      if (android.util.Log.isLoggable("guard", android.util.Log.DEBUG)) android.util.Log.d("guard", "open " + u.getHost() + u.getPath() + " allowed " + page(u));
      if (under(h, "l.facebook.com", "lm.facebook.com") && u.getQueryParameter("u") != null) u = Uri.parse(u.getQueryParameter("u"));   // skip the click tracker
      else if (page(u)) return false;
      else if (under(h, "facebook.com", "messenger.com")) {   // the rest of Facebook; after signing in it sends you to the news feed
        if (u.getPath() == null || u.getPath().matches("/?|/home\\.php")) v.loadUrl(HOME);
        return true;
      }
      if (r.hasGesture() && ("https".equals(u.getScheme()) || "http".equals(u.getScheme()))) {
        Uri.Builder clean = u.buildUpon();
        if (u.isHierarchical() && u.getQueryParameter("fbclid") != null) {
          clean.clearQuery();
          for (String k : u.getQueryParameterNames()) if (!k.equals("fbclid")) for (String x : u.getQueryParameters(k)) clean.appendQueryParameter(k, x);
        }
        try { startActivity(new Intent(Intent.ACTION_VIEW, clean.build()).addCategory(Intent.CATEGORY_BROWSABLE)); } catch (ActivityNotFoundException e) {}
      }
      return true;   // everything else, including "open in app" links, goes nowhere
    }
    @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
      if (r.isForMainFrame()) v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><meta name=color-scheme content='light dark'>"
          + "<body style='font:18px sans-serif;text-align:center;padding-top:40vh'>Can't reach Facebook<p><a href='" + HOME + "'>Try again</a>", "text/html", "utf-8", null);
    }
    @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
      root.removeView(v); v.destroy(); web = null; recreate(); return true;
    }
  }

  class Chrome extends WebChromeClient {
    // Blank instead of WebView's big grey play icon while a video loads
    @Override public android.graphics.Bitmap getDefaultVideoPoster() { return android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888); }
    // Camera, microphone and location requests are refused by WebChromeClient's defaults and the missing permissions.
    @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
      if (picking != null) picking.onReceiveValue(null);
      picking = cb;
      List<String> types = new ArrayList<>();
      for (String a : p.getAcceptTypes()) for (String t : a.split(",")) if (t.contains("/")) types.add(t.trim());
      Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(types.size() == 1 ? types.get(0) : "*/*");
      if (types.size() > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
      if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
      try { startActivityForResult(i, 1); } catch (ActivityNotFoundException e) { picking = null; return false; }
      return true;
    }
    @Override public void onShowCustomView(View v, CustomViewCallback cb) {
      if (full != null) { cb.onCustomViewHidden(); return; }
      full = v; fullDone = cb; v.setBackgroundColor(Color.BLACK);
      root.addView(v, new FrameLayout.LayoutParams(-1, -1));
      getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
    }
    @Override public void onHideCustomView() {
      if (full == null) return;
      root.removeView(full); full = null; fullDone.onCustomViewHidden();
      getWindow().getInsetsController().show(WindowInsets.Type.systemBars());
    }
  }

  @Override protected void onActivityResult(int q, int res, Intent d) {
    if (q != 1 || picking == null) return;
    List<Uri> out = new ArrayList<>();
    if (res == RESULT_OK && d != null) {
      if (d.getClipData() != null) for (int i = 0; i < d.getClipData().getItemCount(); i++) out.add(d.getClipData().getItemAt(i).getUri());
      else if (d.getData() != null) out.add(d.getData());
    }
    out.removeIf(u -> u == null || !"content".equals(u.getScheme()));
    picking.onReceiveValue(out.isEmpty() ? null : out.toArray(new Uri[0])); picking = null;
  }
  void back() {
    if (full != null) web.getWebChromeClient().onHideCustomView();
    else if (web != null) web.evaluateJavascript("!!(window.__stallsBack && __stallsBack())", closed -> {
      if ("true".equals(closed) || web == null) return;
      if (web.canGoBack()) web.goBack(); else moveTaskToBack(true);
    });
  }
  @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); if (web != null) web.saveState(b); }
  @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
  @Override protected void onPause() { super.onPause(); if (web != null) web.onPause(); CookieManager.getInstance().flush(); remember(); }
  @Override protected void onDestroy() { if (web != null) { root.removeView(web); web.destroy(); web = null; } super.onDestroy(); }
}
