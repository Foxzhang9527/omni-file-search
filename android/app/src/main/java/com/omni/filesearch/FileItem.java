package com.omni.filesearch;

/** 一个被索引到的文件条目 */
public class FileItem {
    public final String name;
    public final String path;
    public final long size;
    public final long mtime;
    public final int type;      // FileType 常量
    public final String ext;    // 小写扩展名，无点

    public FileItem(String name, String path, long size, long mtime, int type, String ext) {
        this.name = name;
        this.path = path;
        this.size = size;
        this.mtime = mtime;
        this.type = type;
        this.ext = ext;
    }
}
