package com.blacklotos0.pixelstarships.core;
import java.util.Arrays;
import java.util.Collections;
public final class AiSchedulePreviewTest {
    public static void main(String[] args) {
        AiSchedulePreview.Row unknown = new AiSchedulePreview.Row(AiSchedulePreview.Truth.UNKNOWN, AiSchedulePreview.Validity.VALID);
        AiSchedulePreview.Row pass = new AiSchedulePreview.Row(AiSchedulePreview.Truth.TRUE, AiSchedulePreview.Validity.VALID);
        AiSchedulePreview.Row blocked = new AiSchedulePreview.Row(AiSchedulePreview.Truth.FALSE, AiSchedulePreview.Validity.VALID);
        java.util.List<AiSchedulePreview.Step> events=AiSchedulePreview.run(Arrays.asList(unknown,pass,blocked),7);
        if (events.size()!=7 || events.get(3).line!=1 || events.get(6).line!=1 ||
                events.get(0).outcome!=AiSchedulePreview.Outcome.CONDITION_UNKNOWN ||
                events.get(1).outcome!=AiSchedulePreview.Outcome.WOULD_EXECUTE ||
                events.get(2).outcome!=AiSchedulePreview.Outcome.CONDITION_FALSE) throw new AssertionError("AI trace lost cyclic order or guessed truth");
        AiSchedulePreview.Row invalid=new AiSchedulePreview.Row(AiSchedulePreview.Truth.TRUE,AiSchedulePreview.Validity.INVALID);
        AiSchedulePreview.Row uncertain=new AiSchedulePreview.Row(AiSchedulePreview.Truth.TRUE,AiSchedulePreview.Validity.UNKNOWN);
        if (AiSchedulePreview.run(Arrays.asList(invalid,uncertain),2).get(0).outcome!=AiSchedulePreview.Outcome.ACTION_INVALID ||
                AiSchedulePreview.run(Arrays.asList(invalid,uncertain),2).get(1).outcome!=AiSchedulePreview.Outcome.ACTION_UNKNOWN)
            throw new AssertionError("Invalid or unknown action treated as valid");
        try { AiSchedulePreview.run(Collections.singletonList(pass),501); throw new AssertionError("Tick bound not enforced"); }
        catch(IllegalArgumentException expected) { }
        try { AiSchedulePreview.run(Collections.nCopies(51,pass),1); throw new AssertionError("Row bound not enforced"); }
        catch(IllegalArgumentException expected) { }
        System.out.println("AiSchedulePreviewTest passed");
    }
}
