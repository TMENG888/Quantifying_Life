package com.insight.quantlife.tests;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import com.insight.quantlife.IntentReasoning;
import com.insight.quantlife.ModelRequests;
import com.insight.quantlife.WikiWorkPolicy;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Actual native request/response capture against a synthetic loopback model endpoint. */
public final class WikiAgentTransportTest extends DocumentEditorTest {
    ServerSocket server;JSONObject captured;volatile Throwable serverFailure;String saved;boolean had,paused;
    String line(InputStream in)throws Exception{ByteArrayOutputStream bytes=new ByteArrayOutputStream();int c;while((c=in.read())!=-1&&c!='\n'){if(c!='\r')bytes.write(c);if(bytes.size()>16000)throw new IOException("Header limit");}return new String(bytes.toByteArray(),StandardCharsets.US_ASCII);}
    JSONObject exchange(JSONObject request,JSONObject reply)throws Exception {
        serverFailure=null;Thread receiver=new Thread(()->{try(Socket socket=server.accept()){
            socket.setSoTimeout(10000);InputStream in=socket.getInputStream();line(in);int size=0;String header;while(!(header=line(in)).isEmpty())if(header.toLowerCase().startsWith("content-length:"))size=Integer.parseInt(header.substring(header.indexOf(':')+1).trim());if(size<1||size>1000000)throw new IOException("Body size");byte[] body=new byte[size];for(int at=0;at<size;){int n=in.read(body,at,size-at);if(n<0)throw new EOFException();at+=n;}captured=new JSONObject(new String(body,StandardCharsets.UTF_8));
            byte[] response=reply.toString().getBytes(StandardCharsets.UTF_8);OutputStream out=socket.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+response.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(response);out.flush();
        }catch(Throwable failure){serverFailure=failure;}});receiver.start();try{return ModelRequests.ask(getTargetContext(),request);}finally{receiver.join(12000);if(serverFailure!=null||receiver.isAlive())throw new Exception("Synthetic HTTP capture failed",serverFailure);}
    }
    JSONObject tool(String name)throws Exception{return new JSONObject().put("name",name).put("description","Synthetic test").put("parameters",new JSONObject().put("type","object"));}
    JSONObject call(String id,String name,String arguments)throws Exception{return new JSONObject().put("id",id).put("type","function").put("function",new JSONObject().put("name",name).put("arguments",arguments));}
    JSONObject response(JSONObject message)throws Exception{return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("finish_reason",message.has("tool_calls")?"tool_calls":"stop").put("message",message)));}
    JSONObject reply(String name,String text)throws Exception{return response(new JSONObject().put("role","assistant").put("content",JSONObject.NULL).put("tool_calls",new JSONArray().put(call("single-tool",name,text))));}
    JSONObject request(String purpose,String name)throws Exception{return new JSONObject().put("purpose",purpose).put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content","Synthetic question, use JSON"))).put("tool",tool(name));}
    void settings(String effort,String protocol)throws Exception{
        h.call("saveSettings",new JSONObject().put("settings",new JSONObject().put("profile",new JSONObject().put("id","deepseek").put("label","Synthetic Wiki transport").put("baseUrl","http://127.0.0.1:"+server.getLocalPort()+"/v1").put("protocol",protocol).put("model","deepseek-flash").put("effort",effort).put("apiKey","synthetic-not-real"))));
        h.call("saveSettings",new JSONObject().put("settings",new JSONObject().put("profile",new JSONObject().put("id","custom").put("label","Unrelated selected model").put("baseUrl","http://127.0.0.1:9/v1").put("protocol","chat").put("model","unrelated-model").put("effort","low").put("apiKey","synthetic-not-real"))));
    }
    void checks()throws Exception{
        server=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));server.setSoTimeout(12000);settings("off","chat");
        JSONArray tools=new JSONArray().put(new JSONObject().put("type","function").put("function",tool("browse_wiki_catalog"))).put(new JSONObject().put("type","function").put("function",tool("read_original_record")));
        JSONArray messages=new JSONArray().put(new JSONObject().put("role","user").put("content","Find original evidence"));JSONObject nav=new JSONObject().put("purpose","knowledge-navigator").put("messages",messages).put("tools",tools);
        JSONObject assistant=new JSONObject().put("role","assistant").put("content",JSONObject.NULL).put("reasoning_content","Synthetic internal context for round-trip transport only").put("tool_calls",new JSONArray().put(call("read-1","read_original_record","{\"id\":\"synthetic-r1\"}")));
        JSONObject result=exchange(nav,response(assistant));check(captured.getString("model").equals("deepseek-flash"),"Navigator selects configured DeepSeek despite another active model");check(captured.getString("reasoning_effort").equals("high")&&captured.getJSONObject("thinking").getString("type").equals("enabled"),"Navigator forces high although stored profile effort is off");check(captured.getString("tool_choice").equals("auto")&&captured.getJSONArray("tools").length()==2,"Navigator exposes multiple selectable tools");
        JSONObject returned=result.getJSONObject("message");check(returned.toString().equals(assistant.toString()),"Navigator returns the complete assistant message including call IDs and required reasoning context");
        messages.put(returned).put(new JSONObject().put("role","tool").put("tool_call_id","read-1").put("content","{\"id\":\"synthetic-r1\",\"text\":\"Original evidence\"}"));exchange(nav,response(new JSONObject().put("role","assistant").put("content","Ready")));
        check(captured.getJSONArray("messages").getJSONObject(1).getString("reasoning_content").equals(assistant.getString("reasoning_content"))&&captured.getJSONArray("messages").getJSONObject(2).getString("tool_call_id").equals("read-1"),"Tool-loop requests preserve previous assistant and tool-result messages");
        JSONArray parallelCalls=new JSONArray();for(int i=0;i<10;i++)parallelCalls.put(call("batch-"+i,"read_original_record","{\"id\":\"synthetic-r"+i+"\"}"));JSONObject parallelMessage=new JSONObject().put("role","assistant").put("content",JSONObject.NULL).put("reasoning_content","Synthetic batch reasoning context").put("tool_calls",parallelCalls);
        result=exchange(nav,response(parallelMessage));check(result.getJSONObject("message").toString().equals(parallelMessage.toString()),"Navigator preserves all ten parallel reads, null content and reasoning context");
        JSONObject financeRequest=new JSONObject(nav.toString()).put("purpose","finance-agent");boolean financeBatchRejected=false;try{exchange(financeRequest,response(parallelMessage));}catch(Exception expected){financeBatchRejected=expected.getMessage().contains("单轮工具调用过多");}check(financeBatchRejected,"Finance retains its eight-call response limit");
        for(int i=10;i<16;i++)parallelCalls.put(call("batch-"+i,"read_original_record","{\"id\":\"synthetic-r"+i+"\"}"));result=exchange(nav,response(parallelMessage));check(result.getJSONObject("message").getJSONArray("tool_calls").length()==16,"Navigator accepts the sixteen-call boundary");
        parallelCalls.put(call("batch-16","read_original_record","{}"));boolean navigatorBatchRejected=false;try{exchange(nav,response(parallelMessage));}catch(Exception expected){navigatorBatchRejected=expected.getMessage().contains("单轮工具调用过多");}check(navigatorBatchRejected,"Navigator rejects more than sixteen response tool calls");
        settings("off","chat");result=exchange(request("knowledge-answer","answer_from_wiki"),reply("answer_from_wiki","{\"answer\":\"Synthetic answer\",\"citations\":[]}"));check(captured.getJSONObject("thinking").getString("type").equals("enabled")&&captured.getString("reasoning_effort").equals("high"),"Answer explicitly enables high thinking even when saved profile is off");check(captured.getJSONObject("tool_choice").getJSONObject("function").getString("name").equals("answer_from_wiki"),"Answer forces only the answer_from_wiki output tool");check(result.has("text")&&!result.has("message")&&new JSONObject(result.getString("text")).getString("answer").equals("Synthetic answer"),"Answer returns parsed tool arguments through the single-result text contract");
        settings("off","chat");result=exchange(request("knowledge-verifier","audit_wiki_answer"),reply("audit_wiki_answer","{\"valid\":true,\"issues\":[]}"));
        check(captured.getString("model").equals("deepseek-flash")&&captured.getString("reasoning_effort").equals("high")&&captured.getJSONObject("thinking").getString("type").equals("enabled"),"Verifier selects DeepSeek with thinking high even when saved effort is off");
        check(captured.getJSONArray("tools").length()==1&&captured.getJSONObject("tool_choice").getJSONObject("function").getString("name").equals("audit_wiki_answer"),"Verifier forces audit_wiki_answer as a single tool rather than a browsing loop");check(result.has("text")&&!result.has("message")&&new JSONObject(result.getString("text")).getBoolean("valid"),"Verifier output remains structured single-tool text");
        check(ModelRequests.settings(getTargetContext()).getJSONObject("profiles").getJSONObject("deepseek").getString("effort").equals("off"),"High verification never mutates the saved profile effort");
        boolean rejected=false;try{ModelRequests.ask(getTargetContext(),request("knowledge-verifier","wrong_tool"));}catch(Exception expected){rejected=expected.getMessage().contains("核验请求无效");}check(rejected,"Verifier rejects an unexpected tool before network I/O");
        JSONObject bailian=new JSONObject();IntentReasoning.apply(bailian,"chat",new URL("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"));check(bailian.getBoolean("enable_thinking")&&bailian.getString("reasoning_effort").equals("high"),"High provider adapter enables Bailian thinking and high effort together");
        settings("off","responses");JSONObject output=new JSONObject().put("output",new JSONArray().put(new JSONObject().put("type","function_call").put("name","audit_wiki_answer").put("arguments","{\"valid\":true,\"issues\":[]}")));result=exchange(request("knowledge-verifier","audit_wiki_answer"),output);
        check(captured.getJSONObject("reasoning").getString("effort").equals("high")&&captured.getJSONObject("tool_choice").getString("name").equals("audit_wiki_answer"),"Responses verifier enables high reasoning and keeps the forced audit tool");check(new JSONObject(result.getString("text")).getBoolean("valid"),"Responses verifier extracts only audit arguments");
    }
    @Override public void onStart(){Bundle out=new Bundle();boolean ok=false;SharedPreferences sp=getTargetContext().getSharedPreferences("secure",0);had=sp.contains("settings");saved=sp.getString("settings",null);paused=WikiWorkPolicy.paused(getTargetContext());try{
        if(!Build.HARDWARE.matches("ranchu|goldfish"))throw new Exception("Emulator only");WikiWorkPolicy.pause(getTargetContext(),true);h=new MainHost(this);h.open();h.js("window.__transportNative=LifeNative;LifeNative={call(action,payload,id){if(action==='ask'){nativeReply({id,error:'Background UI model requests are isolated from transport capture'});return;}__transportNative.call(action,payload,id);}};");checks();ok=true;out.putString("stream","PASS WikiAgentTransportTest: "+passed+" checks\n");
    }catch(Throwable failure){out.putString("stream","FAIL WikiAgentTransportTest: "+android.util.Log.getStackTraceString(failure));}
    finally{try{if(server!=null)server.close();}catch(IOException ignored){}SharedPreferences.Editor editor=sp.edit();if(had)editor.putString("settings",saved);else editor.remove("settings");editor.commit();WikiWorkPolicy.pause(getTargetContext(),paused);if(h!=null)runOnMainSync(()->h.activity.finish());}finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);}
}
