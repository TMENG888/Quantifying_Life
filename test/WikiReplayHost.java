package com.insight.quantlife.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import com.insight.quantlife.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Test APK only: loopback bridge to production read tools using a disposable in-memory fixture. */
public final class WikiReplayHost extends Instrumentation {
    private static final int PORT=8769,MAX_CALLS=3000,MAX_BODY=1024*1024;
    private static final long LIFETIME=60L*60*1000;
    private SQLiteDatabase db;private ServerSocket server;private JSONArray originals,pages;
    private String fixture="backup.json";private long started,cutoff;private int calls,recordCount;private boolean stopping;
    @Override public void onCreate(Bundle args){super.onCreate(args);if(args!=null)fixture=args.getString("fixture","backup.json");start();}
    private static void fields(JSONObject value,String... names)throws Exception{Set<String> allowed=new HashSet<>(Arrays.asList(names));Iterator<String> it=value.keys();while(it.hasNext())if(!allowed.contains(it.next()))throw new Exception("Unsupported request field");}
    private void load()throws Exception{
        if(!fixture.matches("[A-Za-z0-9_.-]+\\.json"))throw new Exception("Use a simple JSON fixture asset filename");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=getContext().getAssets().open(fixture)){byte[] block=new byte[65536];int n;while((n=in.read(block))!=-1){if(bytes.size()+n>128*1024*1024)throw new IOException("Fixture exceeds 128 MB");bytes.write(block,0,n);}}
        JSONObject backup=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));originals=backup.optJSONArray("records");pages=backup.optJSONArray("wikiPages");if(originals==null||pages==null)throw new Exception("Fixture needs records and wikiPages arrays");
        // Only the two arrays are retained. Chat, media, credentials and other backup sections are not used.
        reset(0);
    }
    private static void put(SQLiteDatabase db,String table,JSONObject value)throws Exception{
        ContentValues row=new ContentValues();row.put("id",value.getString("id"));row.put("payload",value.toString());if(table.equals("records")){row.put("type",value.optString("type"));row.put("date",value.optString("date"));}db.insertOrThrow(table,null,row);
    }
    private void reset(long time)throws Exception{
        SQLiteDatabase next=SQLiteDatabase.create(null);int included=0;
        try{
            next.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY,type TEXT,date TEXT,payload TEXT)");next.execSQL("CREATE TABLE wiki_pages(id TEXT PRIMARY KEY,payload TEXT)");
            next.beginTransaction();try{for(int i=0;i<originals.length();i++){JSONObject r=originals.getJSONObject(i);if(time>0&&r.optLong("createdAt")>time)continue;put(next,"records",r);included++;}for(int i=0;i<pages.length();i++)put(next,"wiki_pages",pages.getJSONObject(i));next.setTransactionSuccessful();}finally{next.endTransaction();}
            RecordIndex.create(next);RecordIndex.list(next);WikiInsightStore.create(next);WikiRecordCatalog.create(next);WikiReadStore.create(next);WikiEmbedding.create(next);WikiWorkPolicy.foreground(false);
            while(WikiRecordCatalog.pending(next))WikiRecordCatalog.refresh(next,50);
            while(WikiReadStore.pending(next))WikiReadStore.refresh(next,50);
        }catch(Throwable failure){next.close();throw failure;}
        if(db!=null&&db.isOpen())db.close();db=next;cutoff=time;recordCount=included;
    }
    private JSONObject status()throws Exception{return new JSONObject().put("ready",db!=null&&db.isOpen()).put("port",PORT).put("calls",calls).put("maxCalls",MAX_CALLS).put("records",recordCount).put("pages",pages==null?0:pages.length()).put("cutoffMs",cutoff).put("elapsedMs",SystemClock.elapsedRealtime()-started).put("remainingMs",Math.max(0,LIFETIME-(SystemClock.elapsedRealtime()-started)));}
    private Object execute(JSONObject request)throws Exception{
        fields(request,"action","payload");String action=request.getString("action");JSONObject payload=request.optJSONObject("payload");if(payload==null)payload=new JSONObject();
        switch(action){
            case "status":fields(payload);return status();
            case "stop":fields(payload);stopping=true;return status().put("stopping",true);
            case "reset":{
                fields(payload,"cutoffMs");Object input=payload.opt("cutoffMs");if(!(input instanceof Number))throw new Exception("cutoffMs must be an integer timestamp");double value=((Number)input).doubleValue();if(Double.isNaN(value)||Double.isInfinite(value)||value<0||value!=Math.floor(value)||value>9007199254740991d)throw new Exception("Invalid cutoffMs");reset(((Number)input).longValue());return status();
            }
            case "wikiBrowse":return WikiBrowseTools.execute(db,payload);
            case "getAttendanceFacts":fields(payload,"start","end");return AttendanceStatistics.query(db,payload);
            case "retrieveWikiEvidence":return WikiRetrieval.search(db,new JSONObject().put("wikiEmbedding",new JSONObject().put("enabled",false)),payload,(settings,body)->{throw new Exception("Embedding network is disabled in replay host");});
            case "verifyWikiSources":fields(payload,"sources");return WikiRetrieval.current(db,payload.getJSONArray("sources"));
            default:throw new Exception("Unknown replay action");
        }
    }
    private static String line(InputStream in,int budget)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();int c;while((c=in.read())!=-1){if(c=='\n')break;if(out.size()>=budget)throw new IOException("HTTP line too long");if(c!='\r')out.write(c);}if(c==-1&&out.size()==0)throw new EOFException("Unexpected HTTP EOF");return new String(out.toByteArray(),StandardCharsets.US_ASCII);
    }
    private static JSONObject request(Socket socket)throws Exception{
        InputStream in=socket.getInputStream();String start=line(in,4096);if(!start.matches("POST /(?:api)? HTTP/1\\.[01]"))throw new IOException("Only JSON POST / is supported");int size=-1,headers=0;boolean chunked=false;String header;
        while(!(header=line(in,8192)).isEmpty()){headers+=header.length();if(headers>32768)throw new IOException("Too many HTTP headers");int at=header.indexOf(':');if(at<1)throw new IOException("Malformed HTTP header");String name=header.substring(0,at).trim().toLowerCase(Locale.ROOT),value=header.substring(at+1).trim();if(name.equals("content-length")){if(size!=-1)throw new IOException("Duplicate Content-Length");try{size=Integer.parseInt(value);}catch(NumberFormatException invalid){throw new IOException("Invalid Content-Length");}}if(name.equals("transfer-encoding"))chunked=true;}
        if(chunked||size<1||size>MAX_BODY)throw new IOException("A bounded Content-Length JSON body is required");byte[] body=new byte[size];for(int at=0;at<size;){int n=in.read(body,at,size-at);if(n<0)throw new EOFException("Incomplete JSON body");at+=n;}return new JSONObject(new String(body,StandardCharsets.UTF_8));
    }
    private static void reply(Socket socket,JSONObject value)throws Exception{
        byte[] body=value.toString().getBytes(StandardCharsets.UTF_8);OutputStream out=socket.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "+body.length+"\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(body);out.flush();
    }
    @Override public void onStart(){Bundle result=new Bundle();boolean ok=false;started=SystemClock.elapsedRealtime();try{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");load();server=new ServerSocket(PORT,8,InetAddress.getByName("127.0.0.1"));server.setSoTimeout(1000);Bundle ready=new Bundle();ready.putString("stream","READY WikiReplayHost port="+PORT+" records="+recordCount+" pages="+pages.length()+"\n");sendStatus(0,ready);
        while(!stopping&&calls<MAX_CALLS&&SystemClock.elapsedRealtime()-started<LIFETIME){
            try(Socket socket=server.accept()){socket.setSoTimeout(10000);calls++;JSONObject response;try{response=new JSONObject().put("data",execute(request(socket)));}catch(Exception failure){response=new JSONObject().put("error",failure.getMessage()==null?"Replay request failed":failure.getMessage());}reply(socket,response);}
            catch(SocketTimeoutException idle){}catch(IOException disconnected){/* A disconnected caller does not terminate the replay snapshot. */}
        }
        ok=true;result.putString("stream","PASS WikiReplayHost stopped calls="+calls+"\n");
    }catch(Throwable failure){result.putString("stream","FAIL WikiReplayHost: "+failure.getClass().getSimpleName()+": "+(failure.getMessage()==null?"initialization failed":failure.getMessage())+"\n");}
    finally{try{if(server!=null)server.close();}catch(IOException ignored){}if(db!=null&&db.isOpen())db.close();originals=null;pages=null;}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);}
}
