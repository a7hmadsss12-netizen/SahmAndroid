package com.sahm.download;

import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class TransferIntegrityCheck {
    private static void check(boolean ok){if(!ok)throw new AssertionError("transfer integrity");}
    private static void reject(byte[] bytes,long expected,long limit,boolean cancelled)throws Exception{
        try{TransferIntegrity.copy(new ByteArrayInputStream(bytes),new ByteArrayOutputStream(),expected,limit,()->cancelled,n->{});throw new AssertionError("accepted invalid transfer");}
        catch(IOException expectedFailure){}
    }
    public static void main(String[] args)throws Exception{
        byte[] data={1,2,3};ByteArrayOutputStream out=new ByteArrayOutputStream();
        check(TransferIntegrity.copy(new ByteArrayInputStream(data),out,3,10,()->false,n->{})==3);
        check(java.util.Arrays.equals(data,out.toByteArray()));
        reject(new byte[0],-1,10,false);reject(data,4,10,false);reject(data,-1,2,false);reject(data,3,10,true);
        AtomicBoolean stopped=new AtomicBoolean();
        try{TransferIntegrity.copy(new ByteArrayInputStream(data),new ByteArrayOutputStream(),3,10,stopped::get,n->stopped.set(true));throw new AssertionError("accepted cancelled transfer");}
        catch(IOException expectedFailure){}
    }
}
