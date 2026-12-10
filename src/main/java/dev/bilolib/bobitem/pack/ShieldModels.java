package dev.bilolib.bobitem.pack;

import com.google.gson.*;

/** Model definitions for the modern item-model dispatch and armor equipment assets. */
final class ShieldModels {
    private ShieldModels() {}
    static JsonObject equipment(String namespace,String id,String layer) {
        JsonObject entry=new JsonObject(); entry.addProperty("texture",namespace+":armor/"+id);
        JsonArray textures=new JsonArray(); textures.add(entry);
        JsonObject layers=new JsonObject(); layers.add(layer,textures);
        JsonObject result=new JsonObject(); result.add("layers",layers); return result;
    }
    private static JsonObject ref(String namespace,String id) {
        JsonObject ref=new JsonObject();ref.addProperty("type","minecraft:model");ref.addProperty("model",namespace+":item/"+id);return ref;
    }
    static JsonObject condition(String namespace,String idle,String blocking) {
        JsonObject result=new JsonObject();result.addProperty("type","minecraft:condition");result.addProperty("property","minecraft:using_item");
        result.add("on_true",ref(namespace,blocking));result.add("on_false",ref(namespace,idle));return result;
    }
    private static JsonArray vec(double x,double y,double z){JsonArray a=new JsonArray();a.add(x);a.add(y);a.add(z);return a;}
    private static JsonObject transform(double rx,double ry,double rz,double x,double y,double z,double scale) {
        JsonObject t=new JsonObject();t.add("rotation",vec(rx,ry,rz));t.add("translation",vec(x,y,z));t.add("scale",vec(scale,scale,scale));return t;
    }
    /** Default flat shield sprite pose. Custom 3D shields may supply their own blocking model. */
    static JsonObject display(boolean blocking) {
        JsonObject d=new JsonObject();
        d.add("firstperson_righthand",blocking?transform(0,25,0,-5,4,2,1.25):transform(0,-15,0,3,-1,1,1.1));
        d.add("firstperson_lefthand",blocking?transform(0,-25,0,-5,4,2,1.25):transform(0,15,0,3,-1,1,1.1));
        d.add("thirdperson_righthand",blocking?transform(0,90,0,0,4,2,1.0):transform(0,90,0,0,3,1,1.0));
        d.add("thirdperson_lefthand",blocking?transform(0,-90,0,0,4,2,1.0):transform(0,-90,0,0,3,1,1.0));
        d.add("gui",transform(0,0,0,0,0,0,1));return d;
    }
}
