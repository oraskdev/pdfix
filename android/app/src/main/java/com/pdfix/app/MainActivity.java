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
        getWindow().setStatusBarColor(0xffffffff);
        getWindow().setNavigationBarColor(0xffffffff);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (android.os.Build.VERSION.SDK_INT >= 26 ? android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        web=new WebView(this); web.setBackgroundColor(0xffffffff); setContentView(web);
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
        @JavascriptInterface public void printPdf(String filename,String encoded){
            if(encoded==null||encoded.length()>MAX*4L/3L+8){runOnUiThread(()->message("PDF exceeds print size limit"));return;}
            new Thread(()->{
                try{
                    byte[] data=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);
                    int count;
                    try(com.tom_roush.pdfbox.pdmodel.PDDocument d=com.tom_roush.pdfbox.pdmodel.PDDocument.load(data)){count=d.getNumberOfPages();if(!d.getCurrentAccessPermission().canPrint())throw new IOException("This PDF does not permit printing.");}
                    final int pages=count;
                    runOnUiThread(()->{
                        android.print.PrintManager pm=(android.print.PrintManager)getSystemService(PRINT_SERVICE);
                        if(pm==null){message("Android printing unavailable");return;}
                        pm.print(filename,new android.print.PrintDocumentAdapter(){
                            @Override public void onLayout(android.print.PrintAttributes oldA,android.print.PrintAttributes newA,android.os.CancellationSignal cancel,LayoutResultCallback cb,Bundle extras){
                                if(cancel.isCanceled()){cb.onLayoutCancelled();return;}
                                cb.onLayoutFinished(new android.print.PrintDocumentInfo.Builder(filename).setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages).build(),!newA.equals(oldA));
                            }
                            @Override public void onWrite(android.print.PageRange[] ranges,android.os.ParcelFileDescriptor dest,android.os.CancellationSignal cancel,WriteResultCallback cb){
                                new Thread(()->{
                                    try(OutputStream out=new android.os.ParcelFileDescriptor.AutoCloseOutputStream(dest)){
                                        if(cancel.isCanceled()){cb.onWriteCancelled();return;}
                                        java.util.TreeSet<Integer> selected=new java.util.TreeSet<>();
                                        for(android.print.PageRange r:ranges)for(int i=Math.max(0,r.getStart());i<=Math.min(pages-1,r.getEnd());i++)selected.add(i);
                                        if(selected.isEmpty()){cb.onWriteFailed("No selected pages");return;}
                                        if(selected.size()==pages)out.write(data);
                                        else try(com.tom_roush.pdfbox.pdmodel.PDDocument src=com.tom_roush.pdfbox.pdmodel.PDDocument.load(data);com.tom_roush.pdfbox.pdmodel.PDDocument copy=new com.tom_roush.pdfbox.pdmodel.PDDocument()){
                                            for(int i:selected){if(cancel.isCanceled()){cb.onWriteCancelled();return;}copy.importPage(src.getPage(i));}
                                            copy.save(out);
                                        }
                                        out.flush();
                                        if(cancel.isCanceled())cb.onWriteCancelled();else cb.onWriteFinished(ranges);
                                    }catch(Exception e){cb.onWriteFailed(e.getMessage());}
                                }).start();
                            }
                        },null);
                    });
                }catch(Exception e){runOnUiThread(()->message("Print: "+e.getMessage()));}
            }).start();
        }
        @JavascriptInterface public void sharePdf(String filename,String encoded){
            if(encoded==null||encoded.length()>MAX*4L/3L+8){runOnUiThread(()->message("PDF exceeds share size limit"));return;}
            new Thread(()->{
                try{
                    File folder=new File(getCacheDir(),"shared");if(!folder.exists()&&!folder.mkdirs())throw new IOException("Cannot create sharing folder");
                    File[] prior=folder.listFiles();if(prior!=null)for(File old:prior)if(System.currentTimeMillis()-old.lastModified()>86400000L)old.delete();
                    String safe=filename.replaceAll("[^\\p{L}\\p{N}._ -]","_");if(!safe.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf"))safe+=".pdf";if(safe.length()>100)safe=safe.substring(0,96)+".pdf";
                    File target=new File(folder,java.util.UUID.randomUUID().toString().substring(0,8)+"-"+safe);
                    try(OutputStream out=new FileOutputStream(target)){out.write(android.util.Base64.decode(encoded,android.util.Base64.DEFAULT));}
                    Uri uri=androidx.core.content.FileProvider.getUriForFile(MainActivity.this,getPackageName()+".files",target);
                    runOnUiThread(()->{
                        Intent i=new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        i.setClipData(android.content.ClipData.newRawUri("PDF",uri));
                        startActivity(Intent.createChooser(i,"Share PDF"));
                    });
                }catch(Exception e){runOnUiThread(()->message("Share: "+e.getMessage()));}
            }).start();
        }
        @JavascriptInterface public void replacePdfText(String encoded,int pageIndex,String oldText,String newText) {
            if(encoded==null || encoded.length()>MAX*4L/3L+8 || oldText==null || oldText.isEmpty() || oldText.length()>10000 || newText==null || newText.length()>10000){textEditError("Document or text exceeds editing limits.");return;}
            new Thread(()->{
                try(com.tom_roush.pdfbox.pdmodel.PDDocument doc=com.tom_roush.pdfbox.pdmodel.PDDocument.load(android.util.Base64.decode(encoded,android.util.Base64.DEFAULT))){
                    if(pageIndex<0||pageIndex>=doc.getNumberOfPages())throw new IOException("Page not available.");
                    if(doc.isEncrypted()&&!doc.getCurrentAccessPermission().canModify())throw new IOException("Document does not permit modification.");
                    com.tom_roush.pdfbox.pdmodel.PDPage page=doc.getPage(pageIndex);
                    com.tom_roush.pdfbox.pdfparser.PDFStreamParser parser=new com.tom_roush.pdfbox.pdfparser.PDFStreamParser(page);
                    parser.parse();
                    java.util.List<Object> tokens=parser.getTokens();
                    com.tom_roush.pdfbox.pdmodel.font.PDFont font=null, matchFont=null;
                    java.util.ArrayList<com.tom_roush.pdfbox.pdmodel.font.PDFont> stack=new java.util.ArrayList<>();
                    int match=-1, count=0;
                    for(int i=0;i<tokens.size();i++){
                        Object token=tokens.get(i);
                        if(!(token instanceof com.tom_roush.pdfbox.contentstream.operator.Operator))continue;
                        String op=((com.tom_roush.pdfbox.contentstream.operator.Operator)token).getName();
                        if("q".equals(op))stack.add(font);
                        else if("Q".equals(op)){font=stack.isEmpty()?null:stack.remove(stack.size()-1);}
                        else if("Tf".equals(op)&&i>=2&&tokens.get(i-2) instanceof com.tom_roush.pdfbox.cos.COSName){font=page.getResources()==null?null:page.getResources().getFont((com.tom_roush.pdfbox.cos.COSName)tokens.get(i-2));}
                        else if(font!=null && i>=1 && ("Tj".equals(op)||"TJ".equals(op)||"'".equals(op)||"\"".equals(op))){
                            Object operand=tokens.get(i-1);String decoded=null;
                            if(operand instanceof com.tom_roush.pdfbox.cos.COSString)decoded=decodeText(font,(com.tom_roush.pdfbox.cos.COSString)operand);
                            else if(operand instanceof com.tom_roush.pdfbox.cos.COSArray){
                                StringBuilder sb=new StringBuilder();com.tom_roush.pdfbox.cos.COSArray arr=(com.tom_roush.pdfbox.cos.COSArray)operand;
                                for(int k=0;k<arr.size();k++){com.tom_roush.pdfbox.cos.COSBase obj=arr.getObject(k);if(obj instanceof com.tom_roush.pdfbox.cos.COSString)sb.append(decodeText(font,(com.tom_roush.pdfbox.cos.COSString)obj));}
                                decoded=sb.toString();
                            }
                            if(oldText.equals(decoded)){match=i-1;matchFont=font;count++;}
                        }
                    }
                    if(count!=1||matchFont==null)throw new IOException(count>1?"The same text occurs more than once. Direct editing is ambiguous.":"This line is split across PDF operators, uses unsupported encoding, or is not editable text.");
                    byte[] replacement;
                    try{replacement=matchFont.encode(newText);}catch(Exception ex){throw new IOException("The original PDF font cannot represent the replacement characters.");}
                    com.tom_roush.pdfbox.cos.COSString value=new com.tom_roush.pdfbox.cos.COSString(replacement);
                    if(tokens.get(match) instanceof com.tom_roush.pdfbox.cos.COSArray){com.tom_roush.pdfbox.cos.COSArray a=new com.tom_roush.pdfbox.cos.COSArray();a.add(value);tokens.set(match,a);}else tokens.set(match,value);
                    com.tom_roush.pdfbox.pdmodel.common.PDStream stream=new com.tom_roush.pdfbox.pdmodel.common.PDStream(doc);
                    try(OutputStream out=stream.createOutputStream(com.tom_roush.pdfbox.cos.COSName.FLATE_DECODE)){new com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter(out).writeTokens(tokens);}
                    page.setContents(stream);
                    ByteArrayOutputStream out=new ByteArrayOutputStream();doc.save(out);
                    byte[] result=out.toByteArray();if(result.length>MAX)throw new IOException("Edited PDF exceeds the 64 MB limit.");
                    runOnUiThread(()->web.evaluateJavascript("window.pdfixTextChunks=[]",null));
                    for(int offset=0;offset<result.length;offset+=49152){
                        byte[] chunk=java.util.Arrays.copyOfRange(result,offset,Math.min(result.length,offset+49152));String b64=android.util.Base64.encodeToString(chunk,android.util.Base64.NO_WRAP);
                        runOnUiThread(()->web.evaluateJavascript("window.pdfixTextChunks.push("+JSONObject.quote(b64)+")",null));
                    }
                    runOnUiThread(()->web.evaluateJavascript("window.pdfixTextEditDone()",null));
                }catch(Exception e){textEditError(e.getMessage()==null?"This PDF cannot be directly edited.":e.getMessage());}
            }).start();
        }
        private String decodeText(com.tom_roush.pdfbox.pdmodel.font.PDFont font,com.tom_roush.pdfbox.cos.COSString str)throws IOException{
            StringBuilder sb=new StringBuilder();ByteArrayInputStream in=new ByteArrayInputStream(str.getBytes());
            while(in.available()>0){int code=font.readCode(in);String uni=font.toUnicode(code);if(uni==null)return "";sb.append(uni);}
            return sb.toString();
        }
        private void textEditError(String error){runOnUiThread(()->web.evaluateJavascript("window.pdfixTextEditError("+JSONObject.quote(error)+")",null));}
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
    @Override public void onBackPressed(){if(web==null){super.onBackPressed();return;}web.evaluateJavascript("typeof window.pdfixHandleBack==='function' && window.pdfixHandleBack()",r->{if(!"true".equals(r))super.onBackPressed();});}
    private void message(String s){Toast.makeText(this,s==null?"Operation failed":s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){if(web!=null){web.removeJavascriptInterface("PDFixAndroid");web.destroy();}super.onDestroy();}
}
