package com.sahm.download;

import android.app.Instrumentation;
import android.content.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.*;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SahmEightTest {
    @Test public void publicPlatformsAndRangeValidation()throws Exception{
        assertEquals(4,SharedLinks.links("https://www.tiktok.com/@account/video/123\nhttps://x.com/user/status/123 https://pin.it/key https://files.example/file.pdf?x=1").size());
        assertFalse(SharedLinks.valid("https://instagram.com.example/fake"));
        assertFalse(SharedLinks.valid("https://name:secret@x.com/status/1"));
        assertTrue(FileTransfer.validRange("bytes 50-99/100",50,100,50));
        assertFalse(FileTransfer.validRange("bytes 51-99/100",50,100,49));
        assertTrue(Updates.newer("v8.0.1","8.0.0"));assertFalse(Updates.newer("v7.9.4","8.0.0"));
        assertEquals("sahm.apk",FileTransfer.fileName("https://files.example/a/sahm.apk"));
    }
    @Test public void persistentScheduledPauseResumeAndRemoval()throws Exception{
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        String url="https://files.example/test.zip";
        Jobs j=Jobs.add(c,url,-5,false,"",System.currentTimeMillis()+3600000,true);
        try{
            assertEquals(j.id,Jobs.duplicate(c,url,-5,false,"").id);
            assertTrue(Jobs.read(c,j.id).wifi);assertEquals(Jobs.WAIT,j.state);
            Jobs.action(c,j.id,"pause");assertEquals(Jobs.PAUSE,Jobs.read(c,j.id).state);
            Jobs.action(c,j.id,"resume");Jobs next=Jobs.read(c,j.id);
            assertEquals(Jobs.WAIT,next.state);assertNotEquals(j.workerId,next.workerId);
            assertFalse(j.update(c,Jobs.DONE,100,"stale"));
        }finally{Jobs.action(c,j.id,"remove");}
        assertNull(Jobs.read(c,j.id));
    }
    @Test public void streamingFileRoundTrip()throws Exception{
        com.google.crypto.tink.streamingaead.StreamingAeadConfig.register();
        com.google.crypto.tink.KeysetHandle key=com.google.crypto.tink.KeysetHandle.generateNew(com.google.crypto.tink.streamingaead.StreamingAeadKeyTemplates.AES128_GCM_HKDF_4KB);
        com.google.crypto.tink.StreamingAead streaming=key.getPrimitive(com.google.crypto.tink.StreamingAead.class);
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File f=File.createTempFile("demo",".vault",c.getCacheDir());byte[] sample=new byte[65537];new Random(17).nextBytes(sample);
        try{
            try(OutputStream out=streaming.newEncryptingStream(new FileOutputStream(f),f.getName().getBytes("UTF-8"))){out.write(sample);}
            try(DataInputStream in=Vault.reader(streaming,f)){byte[] b=new byte[sample.length];in.readFully(b);assertArrayEquals(sample,b);assertEquals(-1,in.read());}
        }finally{f.delete();}
    }
}
