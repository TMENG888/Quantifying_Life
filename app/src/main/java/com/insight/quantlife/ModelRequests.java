package com.insight.quantlife;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.view.View;
import android.view.ActionMode;
import android.view.inputmethod.InputMethodManager;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.xmlpull.v1.XmlPullParser;
import android.util.Xml;


/** Shared encrypted settings and bounded model transport for foreground and background work. */
public final class ModelRequests {
    private static final java.util.concurrent.ScheduledExecutorService unitDeadlines=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"goal-unit-deadline");t.setDaemon(true);return t;});
    public static JSONObject goalProfile(JSONObject settings)throws Exception {
        JSONObject profiles=settings.optJSONObject("profiles");
        if(profiles!=null){String active=settings.optString("activeProfile");JSONObject p=profiles.optJSONObject(active);
            if(p!=null&&InformationTransport.deepseek(p.optString("model"))&&!p.optString("apiKey").trim().isEmpty())return new JSONObject(p.toString()).put("effort","off");
            java.util.List<String> names=new java.util.ArrayList<>();java.util.Iterator<String> it=profiles.keys();while(it.hasNext())names.add(it.next());java.util.Collections.sort(names);
            for(String name:names){p=profiles.optJSONObject(name);if(p!=null&&InformationTransport.deepseek(p.optString("model"))&&!p.optString("apiKey").trim().isEmpty())return new JSONObject(p.toString()).put("effort","off");}
        }
        throw new Exception("请先配置 DeepSeek；也可手动填写单位");
    }
    static JSONObject officialAttachmentProfile(JSONObject settings) throws Exception {
        JSONObject saved=settings.optJSONObject("profiles");
        if(saved!=null){
            java.util.LinkedHashSet<String> ids=new java.util.LinkedHashSet<>();
            ids.add(settings.optString("activeProfile"));
            ids.add("deepseek");
            java.util.Iterator<String> keys=saved.keys();
            while(keys.hasNext())ids.add(keys.next());
            for(String id:ids){
                JSONObject p=saved.optJSONObject(id);
                if(p!=null&&p.optString("baseUrl").matches("(?i)https://api\\.deepseek\\.com(?:/v1)?/?")
                    &&!p.optString("apiKey").trim().isEmpty()){
                    return new JSONObject().put("id","deepseek").put("baseUrl","https://api.deepseek.com/v1")
                        .put("protocol","chat").put("model","deepseek-flash").put("apiKey",p.getString("apiKey"));
                }
            }
        }
        throw new Exception("请在模型配置中保存 DeepSeek 官方 API Key，接口地址为 https://api.deepseek.com/v1");
    }
    private static synchronized SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias("quantlife-secrets")){KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");gen.init(new KeyGenParameterSpec.Builder("quantlife-secrets",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());gen.generateKey();}
        return (SecretKey)ks.getKey("quantlife-secrets",null);
    }
    public static JSONObject settings(android.content.Context context) throws Exception {
        SharedPreferences sp=context.getSharedPreferences("secure",android.content.Context.MODE_PRIVATE);String encrypted=sp.getString("settings",null);if(encrypted==null)return new JSONObject();
        String[] parts=encrypted.split(":");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));
    }
    public static JSONObject ask(android.content.Context context,JSONObject p) throws Exception {
        JSONObject settings=settings(context),profiles=settings.optJSONObject("profiles");String active=settings.optString("activeProfile");
        boolean assistantIntent="assistant-intent".equals(p.optString("purpose")),assistantRecord="assistant-record".equals(p.optString("purpose"));
        boolean officialAttachments=p.optBoolean("officialAttachments");
        boolean attachmentAnalysis="assistant-attachments".equals(p.optString("purpose"))||"life-capture".equals(p.optString("purpose"));
        if(officialAttachments&&!assistantIntent&&!assistantRecord&&!attachmentAnalysis&&!"mounted-record".equals(p.optString("purpose")))
            throw new Exception("附件模型请求用途无效");
        if(assistantIntent&&(p.optJSONObject("tool")==null||!"route_assistant_intent".equals(p.getJSONObject("tool").optString("name"))))throw new Exception("意图识别请求无效");
        boolean tripChoice="assistant-trip-choice".equals(p.optString("purpose"));
        if(tripChoice&&(p.optJSONObject("tool")==null||!"select_trip_option".equals(p.getJSONObject("tool").optString("name"))))throw new Exception("出行选项请求无效");
        if(!officialAttachments&&(assistantIntent||assistantRecord||tripChoice)){try{goalProfile(settings);}catch(Exception missing){throw new Exception("请先配置 DeepSeek，AI 助手使用 DeepSeek 理解意图");}}
        boolean finance="finance-agent".equals(p.optString("purpose")),knowledgeNavigator="knowledge-navigator".equals(p.optString("purpose")),knowledgeAnswer="knowledge-answer".equals(p.optString("purpose")),knowledgeVerifier="knowledge-verifier".equals(p.optString("purpose")),memoryExtraction="memory-extraction".equals(p.optString("purpose"));
        boolean multiTool=finance||knowledgeNavigator;
        if(knowledgeAnswer&&(p.optJSONObject("tool")==null||!"answer_from_wiki".equals(p.getJSONObject("tool").optString("name"))))throw new Exception("知识回答请求无效");
        if(knowledgeVerifier&&(p.optJSONObject("tool")==null||!"audit_wiki_answer".equals(p.getJSONObject("tool").optString("name"))))throw new Exception("知识回答核验请求无效");
        if(knowledgeNavigator||knowledgeAnswer||knowledgeVerifier){try{goalProfile(settings);}catch(Exception missing){throw new Exception("请先配置 DeepSeek，知识库阅读与回答需要 DeepSeek");}}
        boolean assessment="study-assessment".equals(p.optString("purpose"));
        boolean goalLabel="goal-label".equals(p.optString("purpose"));
        if(goalLabel&&(p.optJSONObject("tool")==null||!"summarize_goal_label".equals(p.getJSONObject("tool").optString("name"))))throw new Exception("任务简称请求无效");
        boolean goalUnit="goal-unit".equals(p.optString("purpose")),goalPlan="goal-plan".equals(p.optString("purpose"));
        if(goalUnit&&(p.optJSONObject("tool")==null||!"infer_goal_unit".equals(p.getJSONObject("tool").optString("name"))))throw new Exception("单位识别请求无效");
        if(assessment&&(p.optJSONObject("tool")==null||!p.getJSONObject("tool").optString("name").matches("prepare_study_assessment|grade_study_assessment|audit_study_assessment")))throw new Exception("考核请求无效");
        if(goalLabel){try{goalProfile(settings);}catch(Exception missing){throw new Exception("请先在模型配置中保存 DeepSeek，任务简称会在配置后重试生成");}}
        if(assessment){try{goalProfile(settings);}catch(Exception missing){throw new Exception("请先在模型配置中保存 DeepSeek，文章考核使用 DeepSeek 生成与评阅");}}
        if(finance){try{goalProfile(settings);}catch(Exception missing){throw new Exception("请先配置 DeepSeek，出勤与工资统计需要模型调用工具");}}
        JSONObject profile;if(officialAttachments)profile=officialAttachmentProfile(settings);
        else profile=knowledgeNavigator||knowledgeAnswer||knowledgeVerifier||memoryExtraction||assistantIntent||assistantRecord||attachmentAnalysis||tripChoice||finance||goalLabel||goalUnit||goalPlan||assessment?goalProfile(settings):profiles==null?null:profiles.optJSONObject(active);
        if(profile==null||profile.optString("apiKey").isEmpty())throw new Exception("请先在历史侧栏的「模型配置」中填写 API Key");
        String endpoint=profile.getString("baseUrl"),protocol=profile.optString("protocol","chat");
        if(multiTool&&!protocol.equals("chat"))throw new Exception("工具智能体需要 DeepSeek 的 Chat Completions 兼容接口");
        URL url=new URL(endpoint+(protocol.equals("responses")?"/responses":"/chat/completions"));
        ModelEndpoint.validate(url);
        boolean wiki=WikiModelOutput.applies(p),jsonMode=wiki&&WikiModelOutput.jsonMode(url,protocol,profile.optString("model"));
        if(wiki)p=WikiModelOutput.prepare(p,jsonMode);
        JSONArray chat=p.getJSONArray("messages");JSONObject body=new JSONObject();body.put("model",profile.getString("model"));body.put("stream",false);
        validateDocumentReferences(chat,officialAttachments,profile.getString("apiKey"));
        JSONObject tool=p.optJSONObject("tool");boolean layout=tool!=null&&"plan_record_layout".equals(tool.optString("name"));boolean rewriting="selection-rewrite".equals(p.optString("purpose"));
        String reference=p.optString("illustrationReferenceId");
        if(!reference.isEmpty()){
            if(tool==null||!"prepare_record_illustration".equals(tool.optString("name")))throw new Exception("参考图片只用于笔记配图策划");
            byte[] image=readBytes(new java.io.FileInputStream(RecordMedia.file(context,reference)),4*1024*1024);
            JSONObject user=chat.getJSONObject(chat.length()-1);if(!"user".equals(user.optString("role")))throw new Exception("配图请求格式无效");
            user.put("content",new JSONArray().put(new JSONObject().put("type","text").put("text",user.getString("content"))).put(new JSONObject().put("type","image_url").put("image_url",new JSONObject().put("url","data:image/jpeg;base64,"+Base64.encodeToString(image,Base64.NO_WRAP)))));
        }
        boolean highAnswer=!officialAttachments&&(assistantIntent||assistantRecord||knowledgeNavigator||knowledgeAnswer||knowledgeVerifier);
        String effort=highAnswer?"high":wiki?"off":profile.optString("effort","off");
        if(protocol.equals("responses")) {
            JSONArray input=new JSONArray();String instruction="";
            for(int i=0;i<chat.length();i++){JSONObject m=chat.getJSONObject(i);if(m.getString("role").equals("system")){instruction+=m.getString("content");continue;}
                JSONObject out=new JSONObject();out.put("role",m.getString("role"));Object content=m.get("content");
                if(content instanceof JSONArray){JSONArray items=new JSONArray();JSONArray parts=(JSONArray)content;for(int j=0;j<parts.length();j++){JSONObject part=parts.getJSONObject(j),item=new JSONObject();if(part.getString("type").equals("text")){item.put("type","input_text");item.put("text",part.getString("text"));}else{item.put("type","input_image");item.put("image_url",part.getJSONObject("image_url").getString("url"));}items.put(item);}out.put("content",items);}else out.put("content",content);input.put(out);
            }body.put("instructions",instruction);body.put("input",input);body.put("store",false);body.put("max_output_tokens",assessment?16000:rewriting?12000:assistantIntent||knowledgeAnswer||knowledgeVerifier||wiki||layout?8192:4096);
            if(!effort.equals("off")){JSONObject reasoning=new JSONObject();reasoning.put("effort",effort);body.put("reasoning",reasoning);}
            if(tool!=null){JSONObject t=new JSONObject(tool.toString());t.put("type","function");body.put("tools",new JSONArray().put(t));body.put("tool_choice",(knowledgeVerifier||memoryExtraction||(knowledgeAnswer||wiki||layout||profile.optString("id").equals("deepseek"))&&effort.equals("off"))?new JSONObject().put("type","function").put("name",tool.getString("name")):"auto");}
        } else {
            body.put("messages",chat);body.put("max_tokens",assessment?16000:rewriting?12000:assistantIntent||knowledgeAnswer||knowledgeVerifier||wiki||layout?8192:4096);
            if(tool!=null){JSONObject t=new JSONObject();t.put("type","function");t.put("function",tool);body.put("tools",new JSONArray().put(t));body.put("tool_choice",(knowledgeVerifier||memoryExtraction||(knowledgeAnswer||wiki||layout||profile.optString("id").equals("deepseek"))&&effort.equals("off"))?new JSONObject().put("type","function").put("function",new JSONObject().put("name",tool.getString("name"))):"auto");}
            if(ModelEndpoint.bailian(url)){body.put("enable_thinking",!effort.equals("off"));}
            else if(profile.optString("id").equals("glm")){JSONObject thinking=new JSONObject();thinking.put("type",effort.equals("off")?"disabled":"enabled");body.put("thinking",thinking);}
            else if(assistantIntent||knowledgeNavigator||knowledgeAnswer||knowledgeVerifier||profile.optString("id").equals("deepseek")){body.put("thinking",new JSONObject().put("type",effort.equals("off")?"disabled":"enabled"));if(!effort.equals("off"))body.put("reasoning_effort",effort);}
            else if(!effort.equals("off"))body.put("reasoning_effort",effort);
        }
        if(!officialAttachments&&(assistantIntent||knowledgeNavigator))IntentReasoning.apply(body,protocol,url);
        if(multiTool){
            JSONArray functions=p.getJSONArray("tools");if(functions.length()<1||functions.length()>12||chat.toString().length()>250000)throw new Exception("智能体工具请求超出范围");
            body.put("tools",functions).put("tool_choice","auto").put("max_tokens",knowledgeNavigator?8192:4096);
            String forced=finance?p.optString("forceTool"):"";if(!forced.isEmpty()){
                if(!forced.equals("review_statistics_scope")||functions.length()!=1||!functions.getJSONObject(0).getJSONObject("function").getString("name").equals(forced))throw new Exception("统计复核工具无效");
                body.put("tool_choice",new JSONObject().put("type","function").put("function",new JSONObject().put("name",forced))).put("max_tokens",1024);
            }
        }
        if(jsonMode){body.remove("tools");body.remove("tool_choice");body.put("response_format",new JSONObject().put("type","json_object"));}
        if(goalUnit||goalLabel)body.put(protocol.equals("responses")?"max_output_tokens":"max_tokens",256);
        HttpURLConnection conn=(HttpURLConnection)url.openConnection();conn.setConnectTimeout(goalUnit||goalLabel?8000:20000);conn.setReadTimeout(goalUnit||goalLabel?12000:120000);conn.setInstanceFollowRedirects(false);conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json; charset=utf-8");conn.setRequestProperty("Authorization","Bearer "+profile.getString("apiKey"));
        java.util.concurrent.ScheduledFuture<?> unitDeadline=goalUnit||goalLabel?unitDeadlines.schedule(conn::disconnect,20,java.util.concurrent.TimeUnit.SECONDS):null;
        try {
            try(OutputStream out=conn.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}
            int code=conn.getResponseCode();if(code<200||code>=300){
                if(wiki)throw new WikiFailure(code==401||code==403?"AUTH":code==402?"QUOTA":code==429?"RATE_LIMIT":code==400||code==404||code==422?"CONFIG":"PROVIDER");
                if(code==401||code==403)throw new Exception("模型服务拒绝认证（"+code+"），请检查 API Key 和模型权限");
                if(code==429)throw new Exception("模型服务限流或额度不足，请稍后重试并检查余额");
                if(code==404)throw new Exception("接口或模型不存在（404），请检查 API 地址、协议和模型名称");
                throw new Exception("模型请求失败（HTTP "+code+"）；请检查模型是否支持图片、输入长度与服务状态");
            }
            JSONObject response;try{response=new JSONObject(new String(readBytes(conn.getInputStream(),8*1024*1024),StandardCharsets.UTF_8));}catch(org.json.JSONException invalid){if(wiki)throw new WikiFailure("PROVIDER");throw invalid;}StringBuilder answer=new StringBuilder();
            JSONArray choicesForStatus=response.optJSONArray("choices");if("incomplete".equals(response.optString("status"))||choicesForStatus!=null&&choicesForStatus.length()>0&&"length".equals(choicesForStatus.getJSONObject(0).optString("finish_reason"))){if(wiki)throw new WikiFailure("OUTPUT_TRUNCATED");throw new Exception("模型输出达到上限，结果不完整，请重试");}
            if(multiTool){
                if(choicesForStatus==null||choicesForStatus.length()==0)throw new Exception("模型未返回有效结果");
                JSONObject message=choicesForStatus.getJSONObject(0).getJSONObject("message");
                JSONArray calls=message.optJSONArray("tool_calls");String content=message.optString("content","");
                if((calls==null||calls.length()==0)&&content.trim().isEmpty())throw new Exception("模型返回空结果，请重试");
                if(calls!=null&&calls.length()>(knowledgeNavigator?16:8))throw new Exception("单轮工具调用过多");
                JSONObject result=new JSONObject().put("message",message).put("model",profile.getString("model"));
                if(response.has("usage"))result.put("usage",response.get("usage"));return result;
            }
            if(protocol.equals("responses")){JSONArray outputs=response.optJSONArray("output");if(outputs!=null)for(int i=0;i<outputs.length();i++){JSONObject output=outputs.getJSONObject(i);if("function_call".equals(output.optString("type"))&&(tool==null?"prepare_life_records":tool.optString("name")).equals(output.optString("name"))){answer.setLength(0);answer.append(output.getString("arguments"));break;}JSONArray parts=output.optJSONArray("content");if(parts!=null)for(int j=0;j<parts.length();j++)if("output_text".equals(parts.getJSONObject(j).optString("type")))answer.append(parts.getJSONObject(j).optString("text"));}}
            else{JSONArray choices=response.optJSONArray("choices");if(choices!=null&&choices.length()>0){JSONObject message=choices.getJSONObject(0).getJSONObject("message");JSONArray calls=message.optJSONArray("tool_calls");if(calls!=null){for(int i=0;i<calls.length();i++){JSONObject function=calls.getJSONObject(i).getJSONObject("function");if((tool==null?"prepare_life_records":tool.optString("name")).equals(function.optString("name"))){answer.append(function.getString("arguments"));break;}}}if(answer.length()==0)answer.append(message.optString("content", ""));}}
            if(wiki){String checked=WikiModelOutput.validate(answer.toString(),tool.getJSONObject("parameters"));answer.setLength(0);answer.append(checked);}
            if(answer.toString().trim().isEmpty()||"null".equals(answer.toString().trim()))throw new Exception("模型未返回文本，请稍后重试或检查模型配置");
            JSONObject result=new JSONObject();result.put("text",answer.toString());result.put("model",profile.getString("model"));if(response.has("usage"))result.put("usage",response.get("usage"));return result;
        }finally{if(unitDeadline!=null)unitDeadline.cancel(false);conn.disconnect();}
    }
    private static void validateDocumentReferences(JSONArray messages,boolean official,String key) throws Exception {
        for(int i=0;i<messages.length();i++){
            JSONArray parts=messages.getJSONObject(i).optJSONArray("content");
            if(parts==null)continue;
            for(int j=0;j<parts.length();j++){
                JSONObject part=parts.optJSONObject(j);
                if(part!=null&&"file".equals(part.optString("type"))
                    &&(!official||!ChatAttachmentFiles.canReference(part.optString("file_id"),key)))
                    throw new Exception("无法引用该附件，请重新选择文件后发送");
            }
        }
    }
    private static byte[] readBytes(InputStream input,int max)throws Exception{try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>max)throw new Exception("文件超过大小限制");out.write(buffer,0,n);}return out.toByteArray();}}
}
