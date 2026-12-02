package com.sahm.download;

import java.util.*;
import java.net.URI;

/** Preserve the requested position; use only distinct publicly advertised image candidates. */
final class PublicImageSelection {
    static final int MAX_IMAGES=20;
    static int index(String value){
        if(value==null||!value.matches("[0-9]{1,3}"))return 1;
        try{return Math.max(1,Integer.parseInt(value));}catch(NumberFormatException e){return 1;}
    }
    static int fromPost(String address){
        try{
            String query=new URI(address).getRawQuery();
            if(query!=null)for(String parameter:query.split("&")){
                if(parameter.startsWith("img_index="))return index(parameter.substring(10));
            }
        }catch(Exception ignored){}
        return 1;
    }
    static String select(List<String> images,int requested){
        List<String> distinct=album(images);
        return requested<1||requested>distinct.size()?null:distinct.get(requested-1);
    }
    static List<String> album(List<String> images){
        ArrayList<String> result=new ArrayList<>();
        for(String image:new LinkedHashSet<>(images)){
            if(image==null||image.isEmpty())continue;
            if(result.size()>=MAX_IMAGES)break;
            result.add(image);
        }
        return Collections.unmodifiableList(result);
    }
}
