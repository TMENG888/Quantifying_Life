package com.insight.quantlife.tests;
import android.app.*;import android.os.*;import android.content.*;
import com.insight.quantlife.*;import org.json.*;import java.net.*;import java.io.*;import java.nio.charset.StandardCharsets;

/** Real HttpURLConnection against a device-local synthetic server, never a cloud model. */
public final class WikiTransportTest extends DocumentEditorTest {
 ServerSocket server;JSONObject captured;volatile Throwable serverError;String savedSettings;boolean hadSettings,wasPaused;
 JSONObject schema()throws Exception{return new JSONObject("{\"type\":\"object\",\"required\":[\"summary\",\"sourceIds\"],\"properties\":{\"summary\":{\"type\":\"string\"},\"sourceIds\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},\"minItems\":1}}}");}
 JSONObject request()throws Exception{return new JSONObject().put("automaticWiki",true).put("messages",new JSONArray().put(new JSONObject().put("role","system").put("content","仅整理原文"))).put("tool",new JSONObject().put("name","compile_learning_wiki").put("parameters",schema()));}
 JSONObject response(String text,String finish,boolean tool)throws Exception{JSONObject message=new JSONObject();if(tool)message.put("tool_calls",new JSONArray().put(new JSONObject().put("function",new JSONObject().put("name","compile_learning_wiki").put("arguments",text))));else message.put("content",text);return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("finish_reason",finish).put("message",message)));}
 String line(InputStream in)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();int c;while((c=in.read())!=-1){if(c=='\n')break;if(c!='\r')out.write(c);if(out.size()>16384)throw new IOException("header limit");}return new String(out.toByteArray(),StandardCharsets.UTF_8);}
 JSONObject exchange(int status,String reply,String expected)throws Exception{
  captured=null;serverError=null;Thread worker=new Thread(()->{try(Socket socket=server.accept()){socket.setSoTimeout(15000);InputStream in=socket.getInputStream();String first=line(in),header;int size=0;while(!(header=line(in)).isEmpty())if(header.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:"))size=Integer.parseInt(header.substring(header.indexOf(':')+1).trim());if(!first.contains("/chat/completions")||size<=0||size>100000)throw new IOException("unexpected request");byte[] bytes=new byte[size];for(int offset=0;offset<size;){int n=in.read(bytes,offset,size-offset);if(n<0)throw new EOFException();offset+=n;}captured=new JSONObject(new String(bytes,StandardCharsets.UTF_8));byte[] data=reply.getBytes(StandardCharsets.UTF_8);OutputStream out=socket.getOutputStream();out.write(("HTTP/1.1 "+status+" Test\r\nContent-Type: application/json\r\nContent-Length: "+data.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(data);out.flush();}catch(Throwable e){serverError=e;}},"wiki-synthetic-http");worker.start();JSONObject result=null;String error="";try{result=ModelRequests.ask(getTargetContext(),request());}catch(Exception e){error=WikiFailure.code(e);if(e instanceof WikiFailure)check(!e.getMessage().contains("PRIVATE_PROVIDER_SECRET"),"Provider details never enter public error");}finally{worker.join(18000);}if(worker.isAlive()||serverError!=null)throw new Exception("Local transport fixture failed",serverError);check(error.equals(expected),"HTTP model response classified as "+(expected.isEmpty()?"success":expected));return result;
 }
 void transport()throws Exception{
  SharedPreferences preferences=getTargetContext().getSharedPreferences("secure",0);hadSettings=preferences.contains("settings");savedSettings=preferences.getString("settings",null);wasPaused=WikiWorkPolicy.paused(getTargetContext());WikiWorkPolicy.pause(getTargetContext(),true);
  server=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));server.setSoTimeout(15000);h=new MainHost(this);h.open();
  h.call("saveSettings",new JSONObject().put("settings",new JSONObject().put("profile",new JSONObject().put("id","deepseek").put("label","Synthetic local transport").put("baseUrl","http://127.0.0.1:"+server.getLocalPort()+"/v1").put("protocol","chat").put("model","deepseek-flash").put("effort","high").put("apiKey","synthetic-not-a-real-key"))));
  String valid="{\"summary\":\"原文明确写明尚未上线。\",\"sourceIds\":[\"test-record\"]}";
  JSONObject result=exchange(200,response(valid,"tool_calls",true).toString(),"");check(new JSONObject(result.getString("text")).getString("summary").contains("尚未上线"),"Valid named tool arguments survive the real network path");
  check(captured.getJSONObject("tool_choice").getJSONObject("function").getString("name").equals("compile_learning_wiki")&&!captured.has("response_format"),"Unknown compatible endpoint uses explicit tool choice without assuming JSON-mode support");
  check(captured.getInt("max_tokens")==8192&&!captured.getBoolean("stream")&&captured.getJSONObject("thinking").getString("type").equals("disabled"),"Background Wiki has adequate bounded output and disables thinking independently of chat preference");
  check(captured.getJSONArray("messages").getJSONObject(0).getString("content").contains("JSON 格式样例"),"Wire request includes schema and JSON example");
  exchange(200,response("   \n ","stop",false).toString(),"EMPTY_OUTPUT");
  exchange(200,response("{\"summary\":", "length",true).toString(),"OUTPUT_TRUNCATED");
  exchange(200,response("{\"summary\":", "stop",true).toString(),"INVALID_JSON");
  exchange(200,response("{\"summary\":\"缺少来源\"}","stop",true).toString(),"SCHEMA_INVALID");
  exchange(200,response(valid,"stop",false).toString(),"");
  exchange(403,"PRIVATE_PROVIDER_SECRET","AUTH");
  exchange(429,"PRIVATE_PROVIDER_SECRET","RATE_LIMIT");
  exchange(400,"PRIVATE_PROVIDER_SECRET","CONFIG");
 }
 @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;try{if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");transport();ok=true;out.putString("stream","PASS WikiTransportTest: "+passed+" checks\n");}catch(Throwable error){out.putString("stream","FAIL WikiTransportTest after "+passed+": "+android.util.Log.getStackTraceString(error));}finally{try{if(server!=null)server.close();}catch(Exception ignored){}if(server!=null){SharedPreferences.Editor editor=getTargetContext().getSharedPreferences("secure",0).edit();if(hadSettings)editor.putString("settings",savedSettings);else editor.remove("settings");editor.commit();WikiWorkPolicy.pause(getTargetContext(),wasPaused);}if(h!=null)runOnMainSync(()->h.activity.finish());}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
