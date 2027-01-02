package com.blacklotos0.pixelstarships.core;

import java.nio.file.Files;

public final class TrainingOutboxPolicyTest {
    public static void main(String[] args) throws Exception {
        java.io.File dir=Files.createTempDirectory("outbox-policy-test").toFile();
        java.io.File file=new java.io.File(dir,"queue.json");
        try {
            TrainingOutboxPolicy.write(file,"[1]",8);
            boolean rejected=false;
            try { TrainingOutboxPolicy.write(file,"[123456789]",8); }
            catch(java.io.IOException expected) { rejected=true; }
            if(!rejected || !"[1]".equals(TrainingOutboxPolicy.read(file,8)))
                throw new AssertionError("Oversized write replaced existing queue");
            rejected=false;
            try { TrainingOutboxPolicy.read(file,1); }
            catch(java.io.IOException expected) { rejected=true; }
            if(!rejected || !file.isFile()) throw new AssertionError("Oversized source was not preserved");
            System.out.println("TrainingOutboxPolicyTest passed");
        } finally { Files.deleteIfExists(file.toPath()); Files.deleteIfExists(dir.toPath()); }
    }
}
