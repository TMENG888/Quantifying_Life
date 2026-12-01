package com.insight.quantlife;

import org.json.JSONException;
import java.util.Locale;

/** Stable diagnostic codes; never persist provider bodies, prompts, credentials or source text. */
public final class WikiFailure extends Exception {
 public final String code;
 public WikiFailure(String code){super(message(code));this.code=known(code)?code:"PROCESSING";}
 public static boolean known(String code){return code!=null&&code.matches("EMPTY_OUTPUT|OUTPUT_TRUNCATED|INVALID_JSON|SCHEMA_INVALID|SOURCE_INVALID|SOURCE_CHANGED|AUTH|CONFIG|QUOTA|RATE_LIMIT|TIMEOUT|NETWORK|PROVIDER|PROCESSING|LEGACY_VALIDATION");}
 public static String code(Throwable error){
  if(error instanceof WikiFailure)return ((WikiFailure)error).code;
  if(error instanceof java.net.SocketTimeoutException)return "TIMEOUT";
  String m=String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
  if(m.contains("格式或来源"))return "LEGACY_VALIDATION";
  if(m.matches("(?s).*(401|403|api.?key|密钥|鉴权|认证|授权).*"))return "AUTH";
  if(m.matches("(?s).*(402|余额|quota|额度|insufficient).*"))return "QUOTA";
  if(m.matches("(?s).*(429|rate.limit|限流|too many).*"))return "RATE_LIMIT";
  if(m.matches("(?s).*(404|配置|接口或模型不存在).*"))return "CONFIG";
  if(m.matches("(?s).*(timeout|timed out|超时).*"))return "TIMEOUT";
  if(error instanceof java.io.IOException||m.matches("(?s).*(网络|connect|host|dns|ssl).*"))return "NETWORK";
  if(m.matches("(?s).*(来源.*变化|版本.*变化).*"))return "SOURCE_CHANGED";
  if(m.matches("(?s).*(上限|截断|不完整).*"))return "OUTPUT_TRUNCATED";
  if(m.matches("(?s).*(未返回文本|空白|空响应).*"))return "EMPTY_OUTPUT";
  if(error instanceof JSONException||m.contains("json"))return "INVALID_JSON";
  if(m.matches("(?s).*(来源|引用|证据|片段).*"))return "SOURCE_INVALID";
  if(m.matches("(?s).*(格式|字段|数量无效|主题无效|领域无效|含混|维度).*"))return "SCHEMA_INVALID";
  return "PROCESSING";
 }
 public static boolean retryable(String code){return !"AUTH".equals(code)&&!"CONFIG".equals(code)&&!"QUOTA".equals(code);}
 public static String message(String code){
  switch(code==null?"":code){
   case "EMPTY_OUTPUT":return "模型返回空白内容";
   case "OUTPUT_TRUNCATED":return "模型输出被截断，未保存不完整结果";
   case "INVALID_JSON":return "模型返回的 JSON 无法解析";
   case "SCHEMA_INVALID":return "模型返回字段、类型或数量不符合要求";
   case "SOURCE_INVALID":return "模型返回的来源或原文引用未通过核验";
   case "SOURCE_CHANGED":return "原记录已更新，正在等待最新版本";
   case "AUTH":return "模型授权失败，请检查 API Key 和模型权限";
   case "CONFIG":return "模型接口或配置不可用，请检查地址和模型名称";
   case "QUOTA":return "模型额度不足，请检查余额或配额";
   case "RATE_LIMIT":return "模型服务限流";
   case "TIMEOUT":return "模型请求超时";
   case "NETWORK":return "网络连接失败";
   case "PROVIDER":return "模型服务返回异常响应";
   case "LEGACY_VALIDATION":return "历史校验失败，旧版本未区分格式与来源原因";
   default:return "后台处理未完成；原始记录未修改";
  }
 }
}
