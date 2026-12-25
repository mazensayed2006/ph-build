package org.json;
public class JSONObject {
  public JSONObject() {}
  public JSONObject(String s) throws JSONException {}
  public JSONObject put(String k, Object v) throws JSONException { return this; }
  public JSONObject optJSONObject(String k){ return null; }
  public String optString(String k, String d){ return d; }
  public String optString(String k){ return ""; }
  public String toString(){ return ""; }
}
