package com.tideledger.mobile.game.economy;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/** 存档 IO：写临时文件再改名，避免断电写坏。 */
public final class FileIo implements SaveStore.Io {
    private final File dir;

    public FileIo(File dir) { this.dir = dir; }

    @Override public String read(String name) throws Exception {
        File f = new File(dir, name);
        if (!f.exists()) return "";
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) f.length());
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), "UTF-8");
        } finally { in.close(); }
    }

    @Override public void writeAtomic(String name, String content) throws Exception {
        if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("无法创建目录 " + dir);
        File tmp = new File(dir, name + ".tmp");
        File dst = new File(dir, name);
        FileOutputStream out = new FileOutputStream(tmp);
        try { out.write(content.getBytes("UTF-8")); out.getFD().sync(); } finally { out.close(); }
        if (dst.exists() && !dst.delete()) throw new java.io.IOException("无法覆盖 " + dst);
        if (!tmp.renameTo(dst)) throw new java.io.IOException("改名失败 " + tmp + " -> " + dst);
    }
}
