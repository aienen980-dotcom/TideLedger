package com.tideledger.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.util.Log;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/**
 * In-app updater: asks the release folder whether a newer build exists, and if so
 * downloads it with DownloadManager and hands the result to the system installer.
 * Everything runs off the UI thread; a network failure is silent.
 */
final class UpdateChecker {
    private static final String TAG="TideLedgerUpdate";
    private static final String META="http://39.96.27.88/dl/version.json";
    private final Activity activity;
    private long downloadId=-1;
    private BroadcastReceiver receiver;

    UpdateChecker(Activity activity){ this.activity=activity; }

    void checkOnLaunch(){
        new Thread(()->{
            try {
                String body=read(META);
                JSONObject meta=new JSONObject(body);
                int remoteCode=meta.optInt("code",0);
                String remoteName=meta.optString("name","");
                String apk=meta.optString("apk","");
                PackageInfo self=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0);
                if(remoteCode>self.versionCode && apk.length()>0 && remoteName.length()>0)
                    activity.runOnUiThread(()->prompt(remoteCode,remoteName,apk));
            } catch (Exception error) {
                Log.w(TAG,"update check skipped: "+error.getMessage());
            }
        },"Tide update check").start();
    }

    private void prompt(int code,String name,String apk){
        if(activity.isFinishing()) return;
        new AlertDialog.Builder(activity)
            .setTitle("发现新版本")
            .setMessage("当前版本可以更新到 "+name+"，下载后点一下安装即可，存档不会丢。")
            .setPositiveButton("更新",(d,w)->download(apk))
            .setNegativeButton("以后",null)
            .show();
    }

    private void download(String apk){
        try {
            DownloadManager manager=(DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE);
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse(apk));
            request.setTitle("潮线封锁 更新");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(activity,Environment.DIRECTORY_DOWNLOADS,"TideLedger-update.apk");
            request.setMimeType("application/vnd.android.package-archive");
            downloadId=manager.enqueue(request);
            receiver=new BroadcastReceiver(){
                @Override public void onReceive(Context context,Intent intent){
                    long id=intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1);
                    if(id!=downloadId) return;
                    unregister();
                    install();
                }
            };
            IntentFilter filter=new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if(Build.VERSION.SDK_INT>=33) activity.registerReceiver(receiver,filter,Context.RECEIVER_EXPORTED);
            else activity.registerReceiver(receiver,filter);
        } catch (Exception error) {
            Log.w(TAG,"download failed: "+error.getMessage());
        }
    }

    private void install(){
        try {
            DownloadManager manager=(DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE);
            Uri uri=manager.getUriForDownloadedFile(downloadId);
            if(uri==null) return;
            Intent intent=new Intent(Intent.ACTION_VIEW);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setDataAndType(uri,"application/vnd.android.package-archive");
            activity.startActivity(intent);
        } catch (Exception error) {
            Log.w(TAG,"install failed: "+error.getMessage());
        }
    }

    void unregister(){
        if(receiver!=null) try { activity.unregisterReceiver(receiver); } catch (Exception ignored){}
        receiver=null;
    }

    private static String read(String address) throws Exception {
        HttpURLConnection connection=(HttpURLConnection)new URL(address).openConnection();
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(6000);
        try (BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),"UTF-8"))){
            StringBuilder out=new StringBuilder();
            String line;
            while((line=reader.readLine())!=null) out.append(line).append('\n');
            return out.toString();
        } finally {
            connection.disconnect();
        }
    }
}
