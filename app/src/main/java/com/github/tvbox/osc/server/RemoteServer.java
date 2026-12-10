package com.github.tvbox.osc.server;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.WifiManager;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.JarSiteRuntime;
import com.github.tvbox.osc.event.ServerEvent;
import com.github.tvbox.osc.util.OkGoHelper;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.greenrobot.eventbus.EventBus;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.FileVisitResult;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import fi.iki.elonen.NanoHTTPD;

/**
 * @author pj567
 * @date :2021/1/5
 * @description:
 */
public class RemoteServer extends NanoHTTPD {
    private Context mContext;
    public static int serverPort = 9978;
    private boolean isStarted = false;
    private DataReceiver mDataReceiver;
    private ArrayList<RequestProcess> getRequestList = new ArrayList<>();
    private ArrayList<RequestProcess> postRequestList = new ArrayList<>();

    public RemoteServer(int port, Context context) {
        super(port);
        mContext = context;
        addGetRequestProcess();
        addPostRequestProcess();
    }

    private void addGetRequestProcess() {
        getRequestList.add(new RawRequestProcess(this.mContext, "/", R.raw.index, NanoHTTPD.MIME_HTML));
        getRequestList.add(new RawRequestProcess(this.mContext, "/index.html", R.raw.index, NanoHTTPD.MIME_HTML));
        getRequestList.add(new RawRequestProcess(this.mContext, "/style.css", R.raw.style, "text/css"));
        getRequestList.add(new RawRequestProcess(this.mContext, "/ui.css", R.raw.ui, "text/css"));
        getRequestList.add(new RawRequestProcess(this.mContext, "/jquery.js", R.raw.jquery, "application/x-javascript"));
        getRequestList.add(new RawRequestProcess(this.mContext, "/script.js", R.raw.script, "application/x-javascript"));
        getRequestList.add(new RawRequestProcess(this.mContext, "/favicon.ico", R.drawable.app_icon, "image/x-icon"));
    }

    private void addPostRequestProcess() {
        postRequestList.add(new InputRequestProcess(this));
    }

    @Override
    public void start(int timeout, boolean daemon) throws IOException {
        isStarted = true;
        super.start(timeout, daemon);
        EventBus.getDefault().post(new ServerEvent(ServerEvent.SERVER_SUCCESS));
    }

    @Override
    public void stop() {
        super.stop();
        isStarted = false;
    }

    @Override
    public Response serve(IHTTPSession session) {
        EventBus.getDefault().post(new ServerEvent(ServerEvent.SERVER_CONNECTION));
        if (!session.getUri().isEmpty()) {
            String fileName = session.getUri().trim();
            if (fileName.indexOf('?') >= 0) {
                fileName = fileName.substring(0, fileName.indexOf('?'));
            }
            if (session.getMethod() == Method.GET) {
                for (RequestProcess process : getRequestList) {
                    if (process.isRequest(session, fileName)) {
                        return process.doResponse(session, fileName, session.getParms(), null);
                    }
                }
                if (fileName.equals("/proxy")) return jarProxy(session);
                if (fileName.startsWith("/file/")) {
                    try {
                        SharedFiles share = sharedFiles();
                        File file = share.directory(fileName.substring(6));
                        if (file.isDirectory()) {
                            return createPlainTextResponse(Response.Status.OK, fileList(share, file));
                        }
                        if (file.isFile()) {
                            return newChunkedResponse(Response.Status.OK, "application/octet-stream", new FileInputStream(file));
                        }
                        return createPlainTextResponse(Response.Status.NOT_FOUND, "文件不存在");
                    } catch (IllegalArgumentException e) {
                        return createPlainTextResponse(Response.Status.BAD_REQUEST, e.getMessage());
                    } catch (IOException e) {
                        return createPlainTextResponse(Response.Status.INTERNAL_ERROR, "读取文件失败");
                    }
                } else if (fileName.equals("/dns-query")) {
                    String name = session.getParms().get("name");
                    byte[] rs = null;
                    try {
                        rs = OkGoHelper.dnsOverHttps.lookupHttpsForwardSync(name);
                    } catch (Throwable th) {
                        rs = new byte[0];
                    }
                    return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "application/dns-message", new ByteArrayInputStream(rs), rs.length);
                }
            } else if (session.getMethod() == Method.POST) {
                Map<String, String> files = new HashMap<String, String>();
                try {
                    if (session.getHeaders().containsKey("content-type")) {
                        String hd = session.getHeaders().get("content-type");
                        if (hd != null) {
                            // cuke: 修正中文乱码问题
                            if (hd.toLowerCase().contains("multipart/form-data") && !hd.toLowerCase().contains("charset=")) {
                                Matcher matcher = Pattern.compile("[ |\t]*(boundary[ |\t]*=[ |\t]*['|\"]?[^\"^'^;^,]*['|\"]?)", Pattern.CASE_INSENSITIVE).matcher(hd);
                                String boundary = matcher.find() ? matcher.group(1) : null;
                                if (boundary != null) {
                                    session.getHeaders().put("content-type", "multipart/form-data; charset=utf-8; " + boundary);
                                }
                            }
                        }
                    }
                    session.parseBody(files);
                } catch (IOException IOExc) {
                    return createPlainTextResponse(NanoHTTPD.Response.Status.INTERNAL_ERROR, "SERVER INTERNAL ERROR: IOException: " + IOExc.getMessage());
                } catch (NanoHTTPD.ResponseException rex) {
                    return createPlainTextResponse(rex.getStatus(), rex.getMessage());
                }
                for (RequestProcess process : postRequestList) {
                    if (process.isRequest(session, fileName)) {
                        return process.doResponse(session, fileName, session.getParms(), files);
                    }
                }
                try {
                    Map<String, String> params = session.getParms();
                    if (fileName.equals("/upload")) {
                        File folder = sharedFiles().directory(params.get("path"));
                        if (!folder.isDirectory()) throw new NoSuchFileException("上传目录不存在");
                        boolean uploaded = false;
                        for (Map.Entry<String, String> part : files.entrySet()) {
                            if (!part.getKey().startsWith("files-")) continue;
                            String name = params.get(part.getKey());
                            File target = namedChild(folder, name);
                            File temp = new File(part.getValue());
                            if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
                                unzip(temp, folder);
                            } else {
                                try (InputStream in = new FileInputStream(temp)) {
                                    writeFile(in, target);
                                }
                            }
                            uploaded = true;
                        }
                        if (!uploaded) return createPlainTextResponse(Response.Status.BAD_REQUEST, "请选择文件");
                    } else if (fileName.equals("/newFolder")) {
                        File parent = sharedFiles().directory(params.get("path"));
                        File folder = namedChild(parent, params.get("name"));
                        if (!folder.isDirectory()) {
                            Files.createDirectory(folder.toPath());
                            Files.createFile(new File(folder, ".tvbox_folder").toPath());
                        }
                    } else if (fileName.equals("/delFolder")) {
                        File folder = sharedFiles().child(params.get("path"));
                        if (!folder.isDirectory()) throw new NoSuchFileException("目录不存在");
                        deleteFolder(folder.toPath());
                    } else if (fileName.equals("/delFile")) {
                        File file = sharedFiles().child(params.get("path"));
                        if (!file.isFile()) throw new NoSuchFileException("文件不存在");
                        Files.delete(file.toPath());
                    } else {
                        return getRequestList.get(0).doResponse(session, "", null, null);
                    }
                    return createPlainTextResponse(Response.Status.OK, "OK");
                } catch (IllegalArgumentException e) {
                    return createPlainTextResponse(Response.Status.BAD_REQUEST, e.getMessage());
                } catch (NoSuchFileException e) {
                    return createPlainTextResponse(Response.Status.NOT_FOUND, "文件或目录不存在");
                } catch (IOException e) {
                    return createPlainTextResponse(Response.Status.INTERNAL_ERROR, "文件操作失败");
                }
            }
        }
        //default page: index.html
        return getRequestList.get(0).doResponse(session, "", null, null);
    }

    private Response jarProxy(IHTTPSession session) {
        String remote = session.getRemoteIpAddress();
        if (!"127.0.0.1".equals(remote) && !"::1".equals(remote) && !"0:0:0:0:0:0:0:1".equals(remote)) {
            return createPlainTextResponse(Response.Status.FORBIDDEN, "仅供本机播放器访问");
        }
        try {
            Object[] result = JarSiteRuntime.proxy(new HashMap<>(session.getParms()));
            if (result == null || result.length < 3 || !(result[0] instanceof Number) || !(result[1] instanceof String)) {
                throw new IOException("JAR 未返回代理响应");
            }
            Response.Status status = Response.Status.lookup(((Number) result[0]).intValue());
            if (status == null) throw new IOException("代理响应状态无效");
            Object body = result[2];
            Response response;
            if (body instanceof InputStream) response = newChunkedResponse(status, (String) result[1], (InputStream) body);
            else if (body instanceof byte[]) response = newFixedLengthResponse(status, (String) result[1], new ByteArrayInputStream((byte[]) body), ((byte[]) body).length);
            else response = newFixedLengthResponse(status, (String) result[1], body == null ? "" : body.toString());
            if (result.length > 3 && result[3] instanceof Map) {
                for (Object entry : ((Map<?, ?>) result[3]).entrySet()) {
                    Map.Entry<?, ?> header = (Map.Entry<?, ?>) entry;
                    response.addHeader(String.valueOf(header.getKey()), String.valueOf(header.getValue()));
                }
            }
            return response;
        } catch (Exception | LinkageError e) {
            return createPlainTextResponse(Response.Status.INTERNAL_ERROR, "读取代理流失败");
        }
    }

    public void setDataReceiver(DataReceiver receiver) {
        mDataReceiver = receiver;
    }

    public DataReceiver getDataReceiver() {
        return mDataReceiver;
    }

    public boolean isStarting() {
        return isStarted;
    }

    public String getServerAddress() {
        String ipAddress = getLocalIPAddress(mContext);
        return "http://" + ipAddress + ":" + RemoteServer.serverPort + "/";
    }

    public String getLoadAddress() {
        return "http://127.0.0.1:" + RemoteServer.serverPort + "/";
    }

    public static Response createPlainTextResponse(Response.IStatus status, String text) {
        return newFixedLengthResponse(status, NanoHTTPD.MIME_PLAINTEXT, text);
    }

    public static Response createJSONResponse(Response.IStatus status, String text) {
        return newFixedLengthResponse(status, "application/json", text);
    }

    @SuppressLint("DefaultLocale")
    public static String getLocalIPAddress(Context context) {
        WifiManager wifiManager = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
        int ipAddress = wifiManager.getConnectionInfo().getIpAddress();
        if (ipAddress == 0) {
            try {
                Enumeration<NetworkInterface> enumerationNi = NetworkInterface.getNetworkInterfaces();
                while (enumerationNi.hasMoreElements()) {
                    NetworkInterface networkInterface = enumerationNi.nextElement();
                    String interfaceName = networkInterface.getDisplayName();
                    if (interfaceName.equals("eth0") || interfaceName.equals("wlan0")) {
                        Enumeration<InetAddress> enumIpAddr = networkInterface.getInetAddresses();
                        while (enumIpAddr.hasMoreElements()) {
                            InetAddress inetAddress = enumIpAddr.nextElement();
                            if (!inetAddress.isLoopbackAddress() && inetAddress instanceof Inet4Address) {
                                return inetAddress.getHostAddress();
                            }
                        }
                    }
                }
            } catch (SocketException e) {
                e.printStackTrace();
            }
        } else {
            return String.format("%d.%d.%d.%d", (ipAddress & 0xff), (ipAddress >> 8 & 0xff), (ipAddress >> 16 & 0xff), (ipAddress >> 24 & 0xff));
        }
        return "0.0.0.0";
    }

    String fileTime(long time, String fmt) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(time);
        Date date = calendar.getTime();
        SimpleDateFormat sdf = new SimpleDateFormat(fmt);
        return sdf.format(date);
    }

    private String fileList(SharedFiles share, File file) throws IOException {
        File[] list = file.listFiles();
        JsonObject info = new JsonObject();
        info.addProperty("remote", getServerAddress().replace("http://", "clan://"));
        info.addProperty("del", 0);
        info.addProperty("parent", share.relativePath(file).isEmpty() ? "." : share.relativePath(file.getParentFile()));
        if (list == null) throw new IOException("读取目录失败");
        if (list.length == 0) {
            info.add("files", new JsonArray());
            return info.toString();
        }
        Arrays.sort(list, new Comparator<File>() {
            @Override
            public int compare(File o1, File o2) {
                if (o1.isDirectory() && o2.isFile()) return -1;
                return o1.isFile() && o2.isDirectory() ? 1 : o1.getName().compareTo(o2.getName());
            }
        });
        JsonArray result = new JsonArray();
        for (File f : list) {
            if (f.getName().startsWith(".")) {
                if (f.getName().equals(".tvbox_folder")) {
                    info.addProperty("del", 1);
                }
                continue;
            }
            JsonObject fileObj = new JsonObject();
            fileObj.addProperty("name", f.getName());
            fileObj.addProperty("path", share.relativePath(f));
            fileObj.addProperty("time", fileTime(f.lastModified(), "yyyy/MM/dd aHH:mm:ss"));
            fileObj.addProperty("dir", f.isDirectory() ? 1 : 0);
            result.add(fileObj);
        }
        info.add("files", result);
        return info.toString();
    }

    private SharedFiles sharedFiles() throws IOException {
        File root = new File(mContext.getNoBackupFilesDir(), "shared");
        Files.createDirectories(root.toPath());
        return new SharedFiles(root);
    }

    private static File namedChild(File folder, String name) throws IOException {
        if (name == null || !new File(name).getName().equals(name)) {
            throw new IllegalArgumentException("需要指定文件名");
        }
        return new SharedFiles(folder).child(name);
    }

    static void unzip(File archive, File folder) throws IOException {
        SharedFiles destination = new SharedFiles(folder);
        try (ZipFile zip = new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> validation = zip.entries();
            while (validation.hasMoreElements()) {
                destination.child(validation.nextElement().getName());
            }
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                File target = destination.child(entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(target.toPath());
                    new File(target, ".tvbox_folder").createNewFile();
                } else {
                    Files.createDirectories(target.getParentFile().toPath());
                    try (InputStream in = zip.getInputStream(entry)) {
                        writeFile(in, target);
                    }
                }
            }
        }
    }

    private static void writeFile(InputStream in, File target) throws IOException {
        Path pending = Files.createTempFile(target.getParentFile().toPath(), ".upload-", null);
        try {
            Files.copy(in, pending, StandardCopyOption.REPLACE_EXISTING);
            Files.move(pending, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static void deleteFolder(Path folder) throws IOException {
        Files.walkFileTree(folder, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
                if (failure != null) throw failure;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
