package com.sahm.download;

import java.util.*;

public class PublicImageSelectionCheck {
    private static void check(boolean ok){if(!ok)throw new AssertionError("public image selection");}
    public static void main(String[] args){
        check(PublicImageSelection.fromPost("https://www.instagram.com/p/example/?img_index=2&tracking=1")==2);
        check(PublicImageSelection.fromPost("https://www.instagram.com/p/example/")==1);
        check(PublicImageSelection.index("0")==1);
        check(PublicImageSelection.index("-2")==1);
        check(PublicImageSelection.select(Arrays.asList("first","first","second"),2).equals("second"));
        check(PublicImageSelection.select(Arrays.asList("first"),2)==null);
        check(PublicImageSelection.select(Collections.emptyList(),1)==null);
    }
}
