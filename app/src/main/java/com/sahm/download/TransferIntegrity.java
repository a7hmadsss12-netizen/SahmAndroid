package com.sahm.download;

import java.io.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** A transfer only succeeds when the stream is nonempty, complete, and not cancelled. */
final class TransferIntegrity {
    static long copy(InputStream in,OutputStream out,long expected,long limit,BooleanSupplier stopped,LongConsumer progress)throws IOException{
        if(in==null||out==null)throw new IOException("تعذر فتح الملف");
        if(expected>limit)throw new IOException("حجم الملف يتجاوز الحد المدعوم");
        byte[] buffer=new byte[65536];long total=0;
        while(true){
            if(stopped.getAsBoolean())throw new IOException("Cancelled");
            int n=in.read(buffer);
            if(n<0)break;
            if(stopped.getAsBoolean())throw new IOException("Cancelled");
            if(n==0)continue;
            if(n>limit-total)throw new IOException("حجم الملف يتجاوز الحد المدعوم");
            out.write(buffer,0,n);total+=n;progress.accept(total);
        }
        if(stopped.getAsBoolean())throw new IOException("Cancelled");
        if(total==0||expected>=0&&total!=expected)throw new IOException("Incomplete transfer");
        return total;
    }
}
