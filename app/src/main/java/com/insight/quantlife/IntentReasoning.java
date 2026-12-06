package com.insight.quantlife;
import org.json.JSONObject;
import java.net.URL;

/** Request-local intent effort; never mutates the user's saved model profile. */
public final class IntentReasoning {
    public static void apply(JSONObject body,String protocol,URL endpoint)throws Exception {
        if("responses".equals(protocol))body.put("reasoning",new JSONObject().put("effort","high"));
        else {
            if(ModelEndpoint.bailian(endpoint))body.put("enable_thinking",true);
            else body.put("thinking",new JSONObject().put("type","enabled"));
            body.put("reasoning_effort","high");
        }
    }
}
