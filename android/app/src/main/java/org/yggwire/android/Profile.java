package org.yggwire.android;
import org.json.*;
final class Profile {
 static final String DEFAULT_PEER="tcp://ygg-msk-1.averyan.ru:8363";
 final JSONObject raw;final String name;
 private Profile(JSONObject o)throws Exception{raw=o;name=o.getString("name");}
 static Profile from(JSONObject o)throws Exception{return new Profile(o);}
 JSONObject json(){return raw;}
}
