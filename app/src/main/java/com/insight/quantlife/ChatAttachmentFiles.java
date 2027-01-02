package com.insight.quantlife;

import android.content.Context;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Stages selected documents locally and uses short-lived DeepSeek Files API uploads. */
final class ChatAttachmentFiles {
    private static final String FILES_URL = "https://api.deepseek.com/files";
    private static final long CACHE_AGE = 24L * 60 * 60 * 1000;
    private static final String EXTENSIONS = "pdf|docx?|pptx?|xlsx?|epub|mobi";
    private static final ConcurrentHashMap<String, Upload> uploads = new ConcurrentHashMap<>();

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static boolean supports(String name) {
        return extension(name).matches(EXTENSIONS);
    }

    static String purpose(String name) {
        return extension(name).matches("pdf|docx?|pptx?") ? "rich_layout_recognition" : "user_data";
    }

    static JSONObject stage(Context context, String name, byte[] bytes) throws Exception {
        String ext = extension(name);
        if (!ext.matches(EXTENSIONS) || bytes.length == 0) throw new Exception("文档格式不支持或文件为空");
        File dir = directory(context);
        File[] cached = dir.listFiles();
        long cutoff = System.currentTimeMillis() - CACHE_AGE;
        if (cached != null) for (File file : cached) {
            if (file.isFile() && file.lastModified() < cutoff) file.delete();
        }
        String id = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        File file = new File(dir,id);
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        } catch (Exception error) {
            file.delete();
            throw error;
        }
        return new JSONObject().put("kind","document").put("name",name).put("localId",id).put("size",bytes.length);
    }

    static File localFile(Context context, String id, String name) throws Exception {
        if (!id.matches("[a-f0-9]{32}\\.(?:"+EXTENSIONS+")") || !extension(id).equals(extension(name)))
            throw new Exception("文件引用无效，请重新选择附件");
        File retained = new File(retainedDirectory(context),id);
        if (retained.isFile()) return retained;
        File file = new File(directory(context),id);
        if (!file.isFile() || file.lastModified() < System.currentTimeMillis() - CACHE_AGE)
            throw new Exception("附件缓存已过期，请重新选择文件");
        return file;
    }

    static void retain(Context context, String id, String name) throws Exception {
        File source = localFile(context,id,name), target = new File(retainedDirectory(context),id);
        if (target.isFile()) return;
        File temp = File.createTempFile("attachment-",".tmp",target.getParentFile());
        try {
            try (InputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[16384];
                for (int count; (count=in.read(buffer))!=-1;) out.write(buffer,0,count);
                out.getFD().sync();
            }
            if (!temp.renameTo(target) && !target.isFile()) throw new Exception("附件未能保存在本机");
        } finally {
            temp.delete();
        }
    }

    static JSONObject upload(Context context, JSONObject request) throws Exception {
        String name = request.getString("name"), localId = request.getString("localId");
        File file = localFile(context,localId,name);
        String key = ModelRequests.officialAttachmentProfile(ModelRequests.settings(context)).getString("apiKey");
        String boundary = "zhishi-" + UUID.randomUUID();
        byte[] prefix = (field(boundary,"purpose",purpose(name))
            + field(boundary,"expires_after[anchor]","created_at") + field(boundary,"expires_after[seconds]","3600")
            + "--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+safeFilename(name)+"\"\r\n"
            + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] suffix = ("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = open(FILES_URL,"POST",key,145000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
        connection.setFixedLengthStreamingMode(prefix.length+file.length()+suffix.length);
        try {
            try (InputStream in = new FileInputStream(file); OutputStream out = connection.getOutputStream()) {
                out.write(prefix);
                byte[] buffer = new byte[16384];
                for (int n; (n=in.read(buffer))!=-1;) out.write(buffer,0,n);
                out.write(suffix);
            }
            int status = connection.getResponseCode();
            if (status<200||status>=300) throw new Exception(uploadError(status));
            String id = new JSONObject(readResponse(connection)).optString("id");
            if (!validId(id)) throw new Exception("DeepSeek 没有返回有效文件编号");
            long now = System.currentTimeMillis();
            uploads.entrySet().removeIf(entry->entry.getValue().expires<=now);
            uploads.put(id,new Upload(key,now+3600000L));
            return new JSONObject().put("fileId",id);
        } finally {
            connection.disconnect();
        }
    }

    static boolean canReference(String id, String key) {
        Upload upload = uploads.get(id);
        return upload != null && upload.expires>System.currentTimeMillis() && upload.key.equals(key);
    }

    static void release(String id) {
        if (!validId(id)) return;
        Upload upload = uploads.remove(id);
        if (upload == null) return;
        HttpURLConnection connection = null;
        try {
            connection = open(FILES_URL+"/"+id,"DELETE",upload.key,5000);
            connection.getResponseCode();
        } catch (Exception ignored) {
            // The upload expires automatically even if the connection was lost.
        } finally {
            if (connection!=null) connection.disconnect();
        }
    }

    private static boolean validId(String id) { return id.matches("file-api-[A-Za-z0-9_-]{1,120}"); }

    private static File directory(Context context) throws Exception {
        File dir = new File(context.getCacheDir(),"chat-documents");
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new Exception("无法创建聊天文件缓存");
        return dir;
    }

    private static File retainedDirectory(Context context) throws Exception {
        File dir = new File(context.getFilesDir(),"chat-documents");
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new Exception("无法保存聊天附件");
        return dir;
    }

    private static String safeFilename(String name) {
        String ext = extension(name);
        String stem = name.substring(0,name.lastIndexOf('.')).replaceAll("[\\p{Cntrl}\\\"\\\\/]","_");
        int end = stem.offsetByCodePoints(0,Math.min(stem.codePointCount(0,stem.length()),100));
        return (end==0?"document":stem.substring(0,end))+"."+ext;
    }

    private static String field(String boundary,String name,String value) {
        return "--"+boundary+"\r\nContent-Disposition: form-data; name=\""+name+"\"\r\n\r\n"+value+"\r\n";
    }

    private static HttpURLConnection open(String url,String method,String key,int timeout) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)new URL(url).openConnection();
        connection.setRequestMethod(method);
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(timeout);
        connection.setRequestProperty("Authorization","Bearer "+key);
        return connection;
    }

    private static String readResponse(HttpURLConnection connection) throws Exception {
        try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int n; (n=in.read(buffer))!=-1;) {
                if (out.size()+n>65536) throw new Exception("DeepSeek 文件响应过大");
                out.write(buffer,0,n);
            }
            return out.toString("UTF-8");
        }
    }

    private static String uploadError(int status) {
        if (status==401||status==403) return "DeepSeek 官方接口认证失败，请检查模型配置里的 API Key";
        if (status==400||status==422) return "DeepSeek 无法解析该文件，请检查格式和文件是否加密";
        if (status==408||status==504) return "DeepSeek 解析超时，请拆分文件后重试";
        if (status==413) return "文件超出 DeepSeek 接口的大小限制";
        if (status==429) return "DeepSeek 文件接口繁忙，请稍后重试";
        return "DeepSeek 文件接口请求失败（HTTP "+status+"）";
    }

    private static final class Upload {
        final String key;
        final long expires;
        Upload(String key,long expires) { this.key=key; this.expires=expires; }
    }

    private ChatAttachmentFiles() {}
}
