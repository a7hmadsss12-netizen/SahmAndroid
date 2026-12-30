package com.sahm.download;

final class FormatPolicyCheck {
    public static void main(String[] args){if(args.length==1&&args[0].equals("selector")){System.out.print(FormatPolicy.selector());return;}if(args.length==1&&args[0].equals("auto")){System.out.print(FormatPolicy.sort(FormatPolicy.AUTO_VIDEO));return;}System.out.print(FormatPolicy.sort(720));}
}
