package com.pdfix.app;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import android.widget.Toast;
import androidx.webkit.WebViewAssetLoader;
import java.io.*;
import java.util.Base64;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String HOME = "https://appassets.androidplatform.net/assets/index.html";
    private WebView web;
    private ValueCallback<Uri[]> chooser;
    private Uri pendingOpen;
    private boolean ready;
    private byte[] pendingSave;
    private static final int PICK=20, SAVE=21, MAX=64*1024*1024;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(this);
        getWindow().setStatusBarColor(0xff10141c);
        getWindow().setNavigationBarColor(0xff10141c);
        web=new WebView(this); setContentView(web);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        WebViewAssetLoader loader=new WebViewAssetLoader.Builder().addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame() && !HOME.equals(r.getUrl().toString());
            }
            @Override public void onPageFinished(WebView v,String url) { if (HOME.equals(url)) { ready=true; openPending(); } }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if(chooser!=null) chooser.onReceiveValue(null);
                chooser=callback;
                try { startActivityForResult(params.createIntent(),PICK); }
                catch(Exception e) { chooser.onReceiveValue(null); chooser=null; }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(),"PDFixAndroid");
        handleIntent(getIntent()); web.loadUrl(HOME);
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handleIntent(i); openPending(); }
    private void handleIntent(Intent i) {
        if(i==null) return;
        if(Intent.ACTION_VIEW.equals(i.getAction())) pendingOpen=i.getData();
        else if(Intent.ACTION_SEND.equals(i.getAction())) pendingOpen=i.getParcelableExtra(Intent.EXTRA_STREAM);
    }
    private void openPending() {
        if(!ready || pendingOpen==null) return;
        Uri uri=pendingOpen; pendingOpen=null;
        new Thread(()->{
            try(InputStream in=getContentResolver().openInputStream(uri); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                if(in==null) throw new IOException("Cannot open PDF");
                byte[] buf=new byte[49152]; int n,total=0;
                runOnUiThread(()->web.evaluateJavascript("window.pdfixIncoming=[]",null));
                while((n=in.read(buf))!=-1) {
                    total+=n; if(total>MAX) throw new IOException("PDF exceeds the 64 MB share limit");
                    byte[] chunk=java.util.Arrays.copyOf(buf,n);
                    String b64=android.util.Base64.encodeToString(chunk,android.util.Base64.NO_WRAP);
                    runOnUiThread(()->web.evaluateJavascript("window.pdfixIncoming.push("+JSONObject.quote(b64)+")",null));
                }
                String name="shared.pdf";
                try(android.database.Cursor c=getContentResolver().query(uri,null,null,null,null)){
                    if(c!=null && c.moveToFirst()){int idx=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(idx>=0 && c.getString(idx)!=null) name=c.getString(idx);}
                }catch(Exception ignored){}
                String safeName=JSONObject.quote(name);
                runOnUiThread(()->web.evaluateJavascript("window.pdfixOpenIncoming("+safeName+")",null));
            }catch(Exception e){runOnUiThread(()->{web.evaluateJavascript("window.pdfixIncoming=[]",null);message(e.getMessage());});}
        }).start();
    }
    public class Bridge {
        @JavascriptInterface public void securePdf(String filename,String encoded,String password,String mode) {
            if(encoded.length()>MAX*4L/3L+8){runOnUiThread(()->message("File exceeds 64 MB"));return;}
            if(!"lock".equals(mode) && !"unlock".equals(mode))return;
            new Thread(()->{
                try {
                    byte[] data=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);
                    try(com.tom_roush.pdfbox.pdmodel.PDDocument doc=com.tom_roush.pdfbox.pdmodel.PDDocument.load(data,"unlock".equals(mode)?password:"")){
                        if("lock".equals(mode)){
                            com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission ap=new com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission();
                            com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy policy=new com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(java.util.UUID.randomUUID().toString(),password,ap);
                            policy.setEncryptionKeyLength(256);
                            policy.setPreferAES(true);
                            doc.protect(policy);
                        }else { doc.setAllSecurityToBeRemoved(true); }
                        ByteArrayOutputStream out=new ByteArrayOutputStream();doc.save(out);
                        byte[] result=out.toByteArray();
                        runOnUiThread(()->{
                            if(pendingSave!=null){message("Finish the current save first");return;}
                            pendingSave=result;
                            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf").putExtra(Intent.EXTRA_TITLE,filename);
                            try{startActivityForResult(i,SAVE);}catch(Exception e){pendingSave=null;message(e.getMessage());}
                        });
                    }
                }catch(Exception e){runOnUiThread(()->message("PDF security: "+e.getMessage()));}
            }).start();
        }

        @JavascriptInterface public void saveFile(String name,String mime,String data) {
            runOnUiThread(()->{
                try {
                    if(pendingSave!=null){message("Finish the current save first");return;}
                    if(data.length()>MAX*4L/3L+8) throw new IOException("File exceeds 64 MB");
                    if(!"application/pdf".equals(mime) && !"image/png".equals(mime) && !"application/json".equals(mime) && !"text/plain".equals(mime) && !"application/zip".equals(mime)) throw new IOException("Unsupported file type");
                    pendingSave=android.util.Base64.decode(data,android.util.Base64.DEFAULT);
                    Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name);
                    startActivityForResult(i,SAVE);
                }catch(Exception e){pendingSave=null;message(e.getMessage());}
            });
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==PICK && chooser!=null){chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));chooser=null;}
        if(request==SAVE){
            byte[] bytes=pendingSave; pendingSave=null;
            if(result==RESULT_OK && data!=null && bytes!=null){
                try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("Cannot save file");out.write(bytes);message("File saved");}
                catch(Exception e){message(e.getMessage());}
            }
        }
    }
    private void message(String s){Toast.makeText(this,s==null?"Operation failed":s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){if(web!=null){web.removeJavascriptInterface("PDFixAndroid");web.destroy();}super.onDestroy();}
}
