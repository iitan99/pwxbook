package com.pwxbooks.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.webkit.WebViewAssetLoader;

import java.io.OutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MainActivity extends Activity {
    private static final String SITE_HOST = "books.pwxstudy.site";
    private static final String START_URL = "https://" + SITE_HOST + "/index.html";
    private static final int FILE_CHOOSER_REQUEST = 4207;

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private WebViewAssetLoader assetLoader;
    private final Map<String, SaveSession> saveSessions = new ConcurrentHashMap<>();

    private static final class SaveSession {
        final Uri uri;
        final OutputStream output;

        SaveSession(Uri uri, OutputStream output) {
            this.uri = uri;
            this.output = output;
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(Color.rgb(8, 47, 73));
        getWindow().setNavigationBarColor(Color.rgb(8, 47, 73));

        assetLoader = new WebViewAssetLoader.Builder()
                .setDomain(SITE_HOST)
                .addPathHandler("/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        webView = new WebView(this);
        webView.setBackgroundColor(Color.WHITE);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.addJavascriptInterface(new PwxNativeBridge(), "PwxNativeBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (SITE_HOST.equals(uri.getHost()) && "/".equals(uri.getPath())) {
                    return assetLoader.shouldInterceptRequest(Uri.parse("https://" + SITE_HOST + "/index.html"));
                }
                return assetLoader.shouldInterceptRequest(uri);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (SITE_HOST.equals(uri.getHost())) return false;

                if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        return true;
                    } catch (Exception ignored) {
                        return false;
                    }
                }
                return false;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams params
            ) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");

                try {
                    startActivityForResult(
                            Intent.createChooser(intent, "Select a .pwx book"),
                            FILE_CHOOSER_REQUEST
                    );
                } catch (Exception error) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    Toast.makeText(MainActivity.this, "No file picker is available.", Toast.LENGTH_LONG).show();
                    return false;
                }
                return true;
            }
        });

        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return;
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                request.setTitle("PWX Books download");
                request.setDescription("Saving file to Downloads");
                request.setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                );
                request.setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        "PWX-Books-download"
                );
                DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                manager.enqueue(request);
            } catch (Exception error) {
                Toast.makeText(this, "Download could not be started.", Toast.LENGTH_LONG).show();
            }
        });

        if (savedInstanceState != null && webView.restoreState(savedInstanceState) != null) {
            // Restore the previous WebView state, including its navigation history.
        } else {
            webView.loadUrl(START_URL);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != FILE_CHOOSER_REQUEST) return;

        if (filePathCallback == null) return;

        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            results = new Uri[]{data.getData()};
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (webView != null) webView.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        for (String token : saveSessions.keySet()) {
            abortSave(token);
        }
        if (webView != null) {
            webView.removeJavascriptInterface("PwxNativeBridge");
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private String beginSave(String fileName, String mimeType) {
        OutputStream output = null;
        Uri uri = null;
        try {
            String safeName = (fileName == null || fileName.trim().isEmpty())
                    ? "PWX-Book.pwx"
                    : fileName.replaceAll("[\\\\/:*?\"<>|]", "_");

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, safeName);
            values.put(
                    MediaStore.MediaColumns.MIME_TYPE,
                    mimeType == null ? "application/octet-stream" : mimeType
            );
            values.put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/PWX Books"
            );
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            uri = getContentResolver().insert(collection, values);
            if (uri == null) return null;

            output = getContentResolver().openOutputStream(uri, "w");
            if (output == null) {
                getContentResolver().delete(uri, null, null);
                return null;
            }

            String token = UUID.randomUUID().toString();
            saveSessions.put(token, new SaveSession(uri, output));
            return token;
        } catch (Exception error) {
            try {
                if (output != null) output.close();
                if (uri != null) getContentResolver().delete(uri, null, null);
            } catch (Exception ignored) {}
            return null;
        }
    }

    private void appendSaveChunk(String token, String base64Chunk) {
        SaveSession session = saveSessions.get(token);
        if (session == null || base64Chunk == null) return;

        try {
            byte[] bytes = Base64.decode(base64Chunk, Base64.DEFAULT);
            synchronized (session) {
                session.output.write(bytes);
            }
        } catch (Exception error) {
            abortSave(token);
        }
    }

    private boolean finishSave(String token) {
        SaveSession session = saveSessions.remove(token);
        if (session == null) return false;

        try {
            synchronized (session) {
                session.output.flush();
                session.output.close();
            }

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(session.uri, values, null, null);
            runOnUiThread(() -> Toast.makeText(
                    MainActivity.this,
                    "Book saved in Downloads/PWX Books",
                    Toast.LENGTH_LONG
            ).show());
            return true;
        } catch (Exception error) {
            try {
                getContentResolver().delete(session.uri, null, null);
            } catch (Exception ignored) {}
            return false;
        }
    }

    private void abortSave(String token) {
        SaveSession session = saveSessions.remove(token);
        if (session == null) return;
        try {
            synchronized (session) {
                session.output.close();
            }
        } catch (Exception ignored) {}
        try {
            getContentResolver().delete(session.uri, null, null);
        } catch (Exception ignored) {}
    }

    private final class PwxNativeBridge {
        @JavascriptInterface
        public String beginFileSave(String fileName, String mimeType) {
            return beginSave(fileName, mimeType);
        }

        @JavascriptInterface
        public void appendFileChunk(String token, String base64Chunk) {
            appendSaveChunk(token, base64Chunk);
        }

        @JavascriptInterface
        public boolean finishFileSave(String token) {
            return finishSave(token);
        }

        @JavascriptInterface
        public void abortFileSave(String token) {
            abortSave(token);
        }
    }
}
