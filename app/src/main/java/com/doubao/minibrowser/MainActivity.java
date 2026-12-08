package com.doubao.minibrowser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.InputMethodManager;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int C_BAR = 0xFFF2F3F5;
    private static final int C_BAR2 = 0xFFE3E6EA;
    private static final int C_TEXT = 0xFF111827;

    private FrameLayout container;
    private EditText urlBar;
    private ProgressBar bar;
    private TextView tabLabel;
    private final List<WebView> webViews = new ArrayList<>();
    private int current = -1;
    private SharedPreferences prefs;

    // 记录已经由 https 降级到 http 的 host，避免死循环
    private final Set<String> downgraded = new HashSet<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("browser", MODE_PRIVATE);

        LinearLayout rootView = new LinearLayout(this);
        rootView.setOrientation(LinearLayout.VERTICAL);
        rootView.setBackgroundColor(0xFFFFFFFF);

        // ---- 第一行：后退 / 前进 / 地址栏 / GO ----
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row1.setBackgroundColor(C_BAR);
        row1.setPadding(dp(4), dp(4), dp(4), dp(4));

        row1.addView(makeBtn("\u2190", dp(38), new View.OnClickListener() {
            public void onClick(View v) { if (cur() != null && cur().canGoBack()) cur().goBack(); }
        }));
        row1.addView(makeBtn("\u2192", dp(38), new View.OnClickListener() {
            public void onClick(View v) { if (cur() != null && cur().canGoForward()) cur().goForward(); }
        }));

        urlBar = new EditText(this);
        urlBar.setSingleLine(true);
        urlBar.setTextSize(14);
        urlBar.setTextColor(C_TEXT);
        urlBar.setHintTextColor(0xFF9CA3AF);
        urlBar.setHint("搜索或输入网址，如 192.168.1.15:5666");
        urlBar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBar.setBackground(makeRound(0xFFFFFFFF, dp(16)));
        urlBar.setPadding(dp(10), dp(4), dp(10), dp(4));
        urlBar.setSelectAllOnFocus(true);

        // 双击地址栏 = 全选，方便直接输入
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                urlBar.selectAll();
                return true;
            }
        });
        urlBar.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                gd.onTouchEvent(e);
                return false;
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row1.addView(urlBar, lp);

        row1.addView(makeBtn("GO", dp(44), new View.OnClickListener() {
            public void onClick(View v) { open(urlBar.getText().toString()); }
        }));
        rootView.addView(row1);

        // ---- 第二行：收藏 / 书签 / 新标签 / 标签计数 ----
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setBackgroundColor(C_BAR2);
        row2.setPadding(dp(4), dp(2), dp(4), dp(2));

        row2.addView(makeBtn("\u2605 收藏", dp(64), new View.OnClickListener() {
            public void onClick(View v) { addBookmark(); }
        }));
        row2.addView(makeBtn("\u2261 书签", dp(64), new View.OnClickListener() {
            public void onClick(View v) { showBookmarks(); }
        }));
        row2.addView(makeBtn("\uff0b 标签", dp(64), new View.OnClickListener() {
            public void onClick(View v) { newTab("https://www.baidu.com"); }
        }));

        tabLabel = new TextView(this);
        tabLabel.setTextSize(12);
        tabLabel.setTextColor(C_TEXT);
        tabLabel.setGravity(Gravity.CENTER);
        tabLabel.setPadding(dp(6), dp(4), dp(6), dp(4));
        tabLabel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showTabs(); }
        });
        row2.addView(tabLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rootView.addView(row2);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        rootView.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        container = new FrameLayout(this);
        rootView.addView(container, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(rootView);

        urlBar.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                open(urlBar.getText().toString());
                return true;
            }
        });

        String start = "https://www.baidu.com";
        Uri data = getIntent() == null ? null : getIntent().getData();
        if (data != null) start = data.toString();
        newTab(start);
    }

    // ---------- 标签页 ----------

    private WebView newWeb() {
        WebView web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (u != null && (u.startsWith("http://") || u.startsWith("https://"))) v.loadUrl(u);
                return true; // 其他 scheme（baiduboxapp:// intent:// 等）直接忽略
            }

            @Override
            public void onPageFinished(WebView v, String u) {
                if (v == cur()) urlBar.setText(u);
            }

            /**
             * 局域网设备（飞牛 NAS、路由器、Docker 面板）基本都用自签证书，
             * 默认会直接 cancel 导致白屏，这里对私有地址放行，公网地址再问一次。
             */
            @Override
            public void onReceivedSslError(WebView v, final SslErrorHandler handler, SslError error) {
                String url = error.getUrl() == null ? "" : error.getUrl();
                if (isPrivateHost(hostOf(url))) {
                    handler.proceed();
                    return;
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("证书不受信任")
                        .setMessage(url)
                        .setPositiveButton("继续访问", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { handler.proceed(); }
                        })
                        .setNegativeButton("返回", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { handler.cancel(); }
                        })
                        .show();
            }

            /**
             * https 打不开时自动退回 http 重试一次（每个 host 只试一次）。
             * 飞牛这类 NAS 的 5666 端口只有 http，硬塞 https 必然握手失败。
             */
            @Override
            public void onReceivedError(WebView v, int code, String desc, String failingUrl) {
                if (v != cur() || failingUrl == null) return;
                if (failingUrl.startsWith("https://")) {
                    String host = hostOf(failingUrl);
                    if (!downgraded.contains(host)) {
                        downgraded.add(host);
                        v.loadUrl("http://" + failingUrl.substring(8));
                        toastShort("HTTPS 连不上，改用 HTTP 重试");
                        return;
                    }
                }
                showErrorPage(v, failingUrl, desc);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                if (v != cur()) return;
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                bar.setProgress(p);
            }
        });
        return web;
    }

    private void newTab(String url) {
        WebView web = newWeb();
        webViews.add(web);
        container.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        switchTo(webViews.size() - 1);
        if (url != null) web.loadUrl(url);
    }

    private void switchTo(int i) {
        if (i < 0 || i >= webViews.size()) return;
        for (int k = 0; k < webViews.size(); k++) {
            webViews.get(k).setVisibility(k == i ? View.VISIBLE : View.GONE);
        }
        current = i;
        String u = webViews.get(i).getUrl();
        urlBar.setText(u == null ? "" : u);
        updateTabLabel();
    }

    private void closeTab(int i) {
        if (i < 0 || i >= webViews.size() || webViews.size() <= 1) return;
        WebView web = webViews.remove(i);
        container.removeView(web);
        web.destroy();
        switchTo(Math.max(0, Math.min(i, webViews.size() - 1)));
    }

    private WebView cur() {
        if (current < 0 || current >= webViews.size()) return null;
        return webViews.get(current);
    }

    private void updateTabLabel() {
        tabLabel.setText("标签 " + (current + 1) + "/" + webViews.size());
    }

    private void showTabs() {
        final List<String> items = new ArrayList<>();
        for (int i = 0; i < webViews.size(); i++) {
            WebView w = webViews.get(i);
            String t = w.getTitle();
            String u = w.getUrl();
            if (t == null || t.trim().isEmpty()) t = u == null ? "新标签页" : u;
            items.add((i == current ? "\u25cf " : "\u25cb ") + t);
        }
        new AlertDialog.Builder(this)
                .setTitle("标签页")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { switchTo(which); }
                })
                .setNeutralButton("\uff0b 新标签", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { newTab("https://www.baidu.com"); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------- 书签 ----------

    private List<String> loadBookmarks() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString("bookmarks", "");
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            if (line.trim().isEmpty()) continue;
            out.add(line);
        }
        return out;
    }

    private void addBookmark() {
        WebView w = cur();
        if (w == null) return;
        String u = w.getUrl();
        if (u == null || u.isEmpty()) return;
        String t = w.getTitle();
        if (t == null || t.trim().isEmpty()) t = u;
        List<String> list = loadBookmarks();
        for (String line : list) {
            if (line.endsWith("\u0001" + u)) {
                toastShort("已经在书签里了");
                return;
            }
        }
        list.add(t + "\u0001" + u);
        saveBookmarks(list);
        toastShort("已收藏：" + t);
    }

    private void saveBookmarks(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String line : list) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(line);
        }
        prefs.edit().putString("bookmarks", sb.toString()).apply();
    }

    private void showBookmarks() {
        final List<String> list = loadBookmarks();
        if (list.isEmpty()) {
            toastShort("还没有书签，点「★ 收藏」添加");
            return;
        }
        final String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            String[] parts = list.get(i).split("\u0001");
            String t = parts.length > 0 ? parts[0] : list.get(i);
            String u = parts.length > 1 ? parts[1] : "";
            items[i] = t + "\n" + u;
        }
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("书签（长按删除）")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String[] parts = list.get(which).split("\u0001");
                        if (parts.length > 1) open(parts[1]);
                    }
                })
                .setNegativeButton("关闭", null)
                .create();
        dlg.show();
        // 长按删除
        android.widget.ListView lv = dlg.getListView();
        lv.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view, final int pos, long id) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("删除这条书签？")
                        .setMessage(items[pos])
                        .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                list.remove(pos);
                                saveBookmarks(list);
                                toastShort("已删除");
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
                return true;
            }
        });
    }

    // ---------- 导航 ----------

    /** 把用户输入整理成可加载的 URL：内网设备默认 http，公网域名默认 https。 */
    static String normalize(String raw) {
        String u = raw == null ? "" : raw.trim();
        if (u.isEmpty()) return "";
        String lower = u.toLowerCase(Locale.US);

        if (lower.startsWith("http://") || lower.startsWith("https://")) return u;
        // 其他 scheme（baiduboxapp://、intent://）不处理
        if (lower.matches("^[a-z][a-z0-9+.-]*://.*")) return "";

        if (u.contains(" ")) return "https://www.baidu.com/s?wd=" + Uri.encode(u);

        // 带端口：内网设备几乎都是 http
        boolean hasPort = u.matches("^[^/:]+:\\d{1,5}(/.*)?$");
        if (hasPort) return "http://" + u;

        String host = u;
        int slash = host.indexOf('/');
        if (slash >= 0) host = host.substring(0, slash);

        if (looksLikeAddress(host)) {
            // 内网 IP / 单机名 / 未加端口的设备：先用 http
            if (isPrivateHost(host) || !host.contains(".")) return "http://" + u;
            return "https://" + u;
        }
        return "https://www.baidu.com/s?wd=" + Uri.encode(u);
    }

    private static boolean looksLikeAddress(String host) {
        if (host == null || host.isEmpty()) return false;
        if (host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) return true;   // IPv4
        return host.contains(".") && !host.endsWith(".");
    }

    /** 判断是不是局域网 / 本机地址。 */
    static boolean isPrivateHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        if (h.startsWith("[")) return false;
        if (h.equals("localhost") || h.endsWith(".local") || h.endsWith(".lan") || !h.contains(".")) return true;
        String[] p = h.split("\\.");
        if (p.length != 4) return false;
        try {
            int a = Integer.parseInt(p[0]);
            int b = Integer.parseInt(p[1]);
            if (a == 10 || a == 127) return true;
            if (a == 192 && b == 168) return true;
            if (a == 172 && b >= 16 && b <= 31) return true;
            if (a == 169 && b == 254) return true;
        } catch (NumberFormatException ignored) {
        }
        return false;
    }

    private static String hostOf(String url) {
        if (url == null) return "";
        String s = url;
        int i = s.indexOf("://");
        if (i >= 0) s = s.substring(i + 3);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int at = s.indexOf('@');
        if (at >= 0) s = s.substring(at + 1);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        return s;
    }

    private void showErrorPage(WebView v, String url, String desc) {
        String host = hostOf(url);
        String hint = isPrivateHost(host)
                ? "这多半是局域网设备，注意端口：飞牛 NAS 是 5666（http）、5677/cockpit 之类也常见。"
                : "检查一下网络，或者换个地址试试。";
        String html = "<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<body style='font-family:sans-serif;padding:28px 22px;color:#111827;background:#fff'>"
                + "<div style='font-size:19px;font-weight:700;margin-bottom:14px'>打不开这个页面</div>"
                + "<div style='word-break:break-all;color:#374151;font-size:14px;line-height:1.7'>" + esc(url) + "</div>"
                + "<div style='margin-top:12px;color:#6B7280;font-size:13px;line-height:1.7'>" + esc(desc == null ? "" : desc) + "</div>"
                + "<div style='margin-top:18px;padding:12px 14px;background:#F3F4F6;border-radius:10px;font-size:13px;color:#374151;line-height:1.7'>"
                + esc(hint) + "</div></body>";
        v.loadDataWithBaseURL(url, html, "text/html", "utf-8", url);
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void open(String raw) {
        String u = normalize(raw);
        if (u.isEmpty()) return;
        WebView w = cur();
        if (w == null) { newTab(u); return; }
        downgraded.remove(hostOf(u));
        w.loadUrl(u);
        urlBar.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(urlBar.getWindowToken(), 0);
    }

    @Override
    public void onBackPressed() {
        WebView w = cur();
        if (w != null && w.canGoBack()) { w.goBack(); return; }
        if (webViews.size() > 1) { closeTab(current); return; }
        super.onBackPressed();
    }

    // ---------- 小工具 ----------

    private Button makeBtn(String text, int widthPx, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(C_TEXT);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setBackground(makeRound(0x00000000, 0));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(widthPx, dp(34));
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable makeRound(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        if (radius > 0) d.setCornerRadius(radius);
        return d;
    }

    private void toastShort(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}