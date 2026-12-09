package dev.local.sunwindowdemo.pick;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import android.util.Log;

/** 透明中转页：从 MediaStore 读回图片，写入自身缓存，再用自有 FileProvider 交给系统 Sharesheet。 */
public class SystemShareActivity extends Activity {

    public static final String EXTRA_URI = "uri";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uri src = getIntent() == null ? null : getIntent().getParcelableExtra(EXTRA_URI);
        try {
            if (src == null) throw new Exception("没有图片 URI");
            Bitmap bitmap;
            InputStream in = getContentResolver().openInputStream(src);
            if (in == null) throw new Exception("图片读取失败");
            try {
                bitmap = android.graphics.BitmapFactory.decodeStream(in);
            } finally {
                in.close();
            }
            if (bitmap == null) throw new Exception("图片解码失败");

            File cache = new File(getCacheDir(), "shared_image.png");
            OutputStream os = new FileOutputStream(cache);
            try {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
                os.flush();
            } finally {
                os.close();
            }

            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/*");
            Uri providerUri = ExtractFileProvider.sharedUri();
            send.putExtra(Intent.EXTRA_STREAM, providerUri);
            send.setClipData(ClipData.newUri(getContentResolver(), "提取的图片", providerUri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            // 显式给系统面板进程授权，保证它能加载大图预览
            grantUriPermission("com.android.intentresolver", providerUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooser = Intent.createChooser(send, "分享图片");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(chooser);
        } catch (Throwable t) {
            Toast.makeText(this, "提取失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            Log.e("FlymeImgPick", "share activity failed", t);
        }
        finish();
    }
}
