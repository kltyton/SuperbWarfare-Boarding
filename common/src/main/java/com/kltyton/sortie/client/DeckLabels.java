package com.kltyton.sortie.client;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Keep the English command strip independent of localized prompts and speech. */
final class DeckLabels {
    private static final JsonObject ENGLISH=english();
    private static JsonObject english(){
        try(var input=new InputStreamReader(Objects.requireNonNull(DeckLabels.class
                .getResourceAsStream("/assets/sortie/lang/en_us.json")),StandardCharsets.UTF_8)){
            return JsonParser.parseReader(input).getAsJsonObject();
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    static String label(boolean localized,String key,Object... args){
        String full="sortie."+key;
        if(!localized&&ENGLISH.has(full))return String.format(Locale.ROOT,ENGLISH.get(full).getAsString(),args);
        return Component.translatable(full,args).getString();
    }
}
