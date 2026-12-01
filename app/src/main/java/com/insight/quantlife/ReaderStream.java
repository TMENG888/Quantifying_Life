package com.insight.quantlife;
import org.json.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** DeepSeek SSE accumulator. Displays provider-returned reasoning text; never exposes signatures. */
public final class ReaderStream {
 public static final class Failure extends IOException {public Failure(String message){super(message);}}
 public interface Listener {void update(JSONObject snapshot)throws Exception;}
 private final StringBuilder text=new StringBuilder(),reasoning=new StringBuilder();private boolean reasoningTruncated;private final Map<String,JSONObject> calls=new LinkedHashMap<>();
 private JSONObject finalDelta,usage;private String finish="",phase="thinking";private long emitted;private boolean done;
 public void accept(JSONObject chunk)throws Exception{
  if(chunk.has("error"))throw new Failure("DeepSeek 生成失败，请重试");if(chunk.has("usage"))usage=chunk.optJSONObject("usage");
  JSONArray choices=chunk.optJSONArray("choices");if(choices==null||choices.length()==0)return;JSONObject choice=choices.getJSONObject(0),delta=choice.optJSONObject("delta");
  JSONObject ev=choice.optJSONObject("server_tool_event");if(ev!=null){String type=ev.optString("type");JSONObject call=ev.optJSONObject("call");if(call!=null&&type.matches("call_started|call_completed")){
   String key=ev.optInt("step")+":"+call.optString("id",String.valueOf(call.optInt("index")));JSONObject c=calls.get(key);if(c==null)c=new JSONObject();Iterator<String> keys=call.keys();while(keys.hasNext()){String k=keys.next();if(!k.equals("signature")&&!k.equals("reasoning_content"))c.put(k,call.get(k));}c.put("status",type.equals("call_started")?"running":call.optString("status","failed"));calls.put(key,c);phase=type.equals("call_started")?"searching":"thinking";
  }}
  if(delta!=null){Object thinking=delta.opt("reasoning_content");if(thinking instanceof String){String part=(String)thinking;int remaining=Math.max(0,60000-reasoning.length()),keep=Math.min(part.length(),remaining);if(keep>0&&keep<part.length()&&Character.isHighSurrogate(part.charAt(keep-1)))keep--;reasoning.append(part,0,keep);if(keep<part.length())reasoningTruncated=true;}
   Object content=delta.opt("content");if(content instanceof String){text.append((String)content);if(text.length()>100000)throw new Failure("回答过长，请缩小问题范围后重试");if(!((String)content).isEmpty())phase="answering";}
   if(delta.has("server_tool_calls")||delta.has("annotations")){if(finalDelta==null)finalDelta=new JSONObject();for(String key:new String[]{"server_tool_calls","annotations"})if(delta.has(key))finalDelta.put(key,delta.get(key));}
  }
  if(!choice.isNull("finish_reason")&&!choice.optString("finish_reason").isEmpty())finish=choice.getString("finish_reason");
 }
 public JSONObject snapshot()throws Exception{
  JSONArray tools=new JSONArray();int completed=0,failed=0;JSONArray sources=new JSONArray();Set<String> urls=new HashSet<>();
  for(JSONObject call:calls.values()){
   String status=call.optString("status");if(status.equals("completed"))completed++;if(status.equals("failed"))failed++;
   JSONObject tool=new JSONObject().put("type",call.optString("type")).put("status",status);JSONObject action=call.optJSONObject("action");if(action!=null){JSONArray q=action.optJSONArray("queries"),safe=new JSONArray();if(q!=null)for(int i=0;i<Math.min(8,q.length());i++)safe.put(q.optString(i).substring(0,Math.min(q.optString(i).length(),300)));tool.put("queries",safe);putUrl(tool,action.optString("url"));}tools.put(tool);
   JSONArray found=call.optJSONArray("sources");if(found!=null)for(int i=0;i<found.length();i++)addSource(sources,urls,found.optJSONObject(i));addSource(sources,urls,call.optJSONObject("page"));
  }
  JSONObject out=new JSONObject().put("text",text.toString()).put("reasoningText",reasoning.toString()).put("reasoningTruncated",reasoningTruncated).put("phase",phase).put("tools",tools).put("sources",sources).put("annotations",new JSONArray()).put("search",new JSONObject().put("attempted",calls.size()).put("completed",completed).put("failed",failed));
  if(finalDelta!=null){JSONObject result=ReaderExplain.answer(response("stop",text.length()==0?"等待回答":text.toString()));for(String k:new String[]{"sources","annotations","search"})out.put(k,result.get(k));}return out;
 }
 private static void putUrl(JSONObject to,String raw)throws Exception{try{to.put("url",LinkReader.safeUrl(raw).toString());}catch(Exception ignored){}}
 private static void addSource(JSONArray to,Set<String> urls,JSONObject s)throws Exception{if(s==null||to.length()>=40)return;try{String url=LinkReader.safeUrl(s.optString("url")).toString();if(urls.add(url))to.put(new JSONObject().put("url",url).put("title",s.optString("title",url)).put("cited",false));}catch(Exception ignored){}}
 private JSONObject response(String reason,String content)throws Exception{JSONObject message=new JSONObject().put("content",content);if(finalDelta!=null)for(String k:new String[]{"annotations","server_tool_calls"})if(finalDelta.has(k))message.put(k,finalDelta.get(k));JSONObject result=new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("finish_reason",reason).put("message",message)));if(usage!=null)result.put("usage",usage);return result;}
 public JSONObject complete()throws Exception{if(finish.isEmpty())throw new Failure("连接提前结束，回答尚未完成，请重试");JSONObject out=ReaderExplain.answer(response(finish,text.toString()));out.put("tools",snapshot().getJSONArray("tools")).put("reasoningText",reasoning.toString()).put("reasoningTruncated",reasoningTruncated);return out;}
 public JSONObject read(InputStream input,Listener listener,long deadline)throws Exception{
  try(BufferedReader reader=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){StringBuilder data=new StringBuilder();String line;int bytes=0;
   while((line=reader.readLine())!=null){if(Thread.currentThread().isInterrupted())throw new IOException("已停止");if(System.currentTimeMillis()>deadline)throw new java.net.SocketTimeoutException();bytes+=line.length();if(bytes>8*1024*1024||line.length()>1024*1024)throw new Failure("联网响应过大，请缩小问题范围");
    if(line.isEmpty()){if(data.length()>0){String value=data.toString();data.setLength(0);if(value.equals("[DONE]")){done=true;break;}accept(new JSONObject(value));long now=System.currentTimeMillis();if(listener!=null&&(now-emitted>=80||!finish.isEmpty())){listener.update(snapshot());emitted=now;}}}
    else if(line.startsWith("data:")){if(data.length()>0)data.append('\n');data.append(line.substring(5).trim());}
    else if(line.startsWith("{")){throw new Failure("DeepSeek 未返回有效流式回答，请重试");}
   }
   if(data.length()>0&&!done){String value=data.toString();if(!value.equals("[DONE]"))accept(new JSONObject(value));}
   return complete();
  }
 }
}
