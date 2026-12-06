package bd.senap.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    private WebView web;
    private SharedPreferences prefs;
    private volatile boolean discovering = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("senap", MODE_PRIVATE);

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
web.clearCache(true);

        
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Android");
        web.requestFocus();
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("(window.senapBack ? window.senapBack() : false)", value -> {
            if (!"true".equals(value)) {
                finish();
            }
        });
    }

    /** পেজ (JavaScript) থেকে ডাকা যায় এমন অংশ */
    private class Bridge {

        @JavascriptInterface
        public String getPref(String key) {
            return prefs.getString(key, "");
        }

        @JavascriptInterface
        public void setPref(String key, String value) {
            prefs.edit().putString(key, value).apply();
        }

        @JavascriptInterface
        public void delPref(String key) {
            prefs.edit().remove(key).apply();
        }

        @JavascriptInterface
        public void discover() {
            if (discovering) {
                return;
            }
            discovering = true;
            new Thread(() -> {
                String json = doDiscover();
                discovering = false;
                runOnUiThread(() ->
                        web.evaluateJavascript("window.__disc && window.__disc(" + json + ")", null));
            }).start();
        }
    }

    /**
     * একই Wi-Fi বা হটস্পটের সব নেটওয়ার্কে "SENAP_DISCOVER" ডাক পাঠায়।
     * ESP32 নিজের নাম ও IP জানিয়ে উত্তর দেয়। ঠিকানা ধরে ধরে খোঁজা লাগে না।
     */
    private String doDiscover() {
        JSONArray out = new JSONArray();
        Set<String> seen = new HashSet<>();
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            socket.setBroadcast(true);
            socket.setSoTimeout(200);

            byte[] msg = "SENAP_DISCOVER".getBytes("UTF-8");
            List<InetAddress> targets = new ArrayList<>();
            targets.add(InetAddress.getByName("255.255.255.255"));
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                NetworkInterface ni = en.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) {
                        continue;
                    }
                } catch (Exception e) {
                    continue;
                }
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress br = ia.getBroadcast();
                    if (br != null) {
                        targets.add(br);
                    }
                }
            }

            byte[] buf = new byte[256];
            long end = System.currentTimeMillis() + 2600;
            int round = 0;
            while (System.currentTimeMillis() < end) {
                if (round < 4) {
                    for (InetAddress t : targets) {
                        try {
                            socket.send(new DatagramPacket(msg, msg.length, t, 4210));
                        } catch (Exception ignored) {
                        }
                    }
                    round++;
                }
                long until = System.currentTimeMillis() + 600;
                while (System.currentTimeMillis() < until) {
                    try {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        socket.receive(p);
                        String r = new String(p.getData(), 0, p.getLength(), "UTF-8");
                        if (!r.startsWith("SENAP|")) {
                            continue;
                        }
                        String[] parts = r.split("\\|");
                        String name = parts.length > 1 ? parts[1] : "SENAP BD";
                        String ip = parts.length > 2 ? parts[2] : p.getAddress().getHostAddress();
                        if (ip.length() == 0) {
                            ip = p.getAddress().getHostAddress();
                        }
                        if (seen.add(ip)) {
                            JSONObject o = new JSONObject();
                            o.put("name", name);
                            o.put("ip", ip);
                            out.put(o);
                        }
                    } catch (SocketTimeoutException ignored) {
                    }
                }
                if (out.length() > 0 && round >= 2) {
                    break;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
        return out.toString();
    }
}
