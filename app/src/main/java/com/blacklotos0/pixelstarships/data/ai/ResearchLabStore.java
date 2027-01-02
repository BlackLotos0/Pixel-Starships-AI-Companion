package com.blacklotos0.pixelstarships.data.ai;
import com.blacklotos0.pixelstarships.core.ResearchLab;
import org.json.*;
import java.util.*;

/** Round-trips all local experiment/observation revisions, never invents or overwrites evidence. */
public final class ResearchLabStore {
    private static final int MAX_JSON=2_000_000;
    public static String encode(ResearchLab.Journal journal)throws JSONException{
        JSONArray plans=new JSONArray(),observations=new JSONArray();
        for(ResearchLab.Experiment x:journal.experiments){
            JSONArray steps=new JSONArray();for(ResearchLab.Step s:x.plan)steps.put(new JSONObject()
                .put("condition",s.condition).put("action",s.action).put("state",s.testState).put("expected",s.expectedObservation));
            plans.put(new JSONObject().put("id",x.id).put("revision",x.revision).put("timestamp",x.timestampMillis)
                .put("profile",x.profile).put("script",x.scriptVersion).put("hypothesis",x.hypothesis).put("context",x.context).put("steps",steps));
        }
        for(ResearchLab.Observation o:journal.observations)observations.put(new JSONObject()
            .put("id",o.id).put("revision",o.revision).put("timestamp",o.timestampMillis).put("experiment",o.experimentId)
            .put("experiment_revision",o.experimentRevision).put("observed",o.observedResult).put("source",o.source.name())
            .put("reference",o.sourceReference).put("confidence",o.confidence.name()).put("result",o.result.name()));
        String result=new JSONObject().put("schema",ResearchLab.SCHEMA_VERSION).put("experiments",plans).put("observations",observations).toString();
        if(result.length()>MAX_JSON)throw new IllegalArgumentException("Локальный журнал достиг ограничения размера.");
        return result;
    }
    public static ResearchLab.Journal decode(String raw)throws JSONException{
        if(raw==null||raw.isEmpty())return new ResearchLab.Journal();
        if(raw.length()>MAX_JSON)throw new IllegalArgumentException("Журнал слишком большой");
        JSONObject root=new JSONObject(raw);if(root.getInt("schema")!=ResearchLab.SCHEMA_VERSION)throw new IllegalArgumentException("Неподдерживаемая версия журнала");
        List<ResearchLab.Experiment> plans=new ArrayList<>();List<ResearchLab.Observation> observations=new ArrayList<>();
        JSONArray p=root.getJSONArray("experiments"),o=root.getJSONArray("observations");
        if((long)p.length()+o.length()>ResearchLab.MAX_REVISIONS)throw new IllegalArgumentException("Журнал слишком большой");
        for(int i=0;i<p.length();i++){
            JSONObject x=p.getJSONObject(i);JSONArray array=x.getJSONArray("steps");List<ResearchLab.Step> steps=new ArrayList<>();
            for(int j=0;j<array.length();j++){JSONObject s=array.getJSONObject(j);steps.add(new ResearchLab.Step(s.getString("condition"),s.getString("action"),s.getString("state"),s.getString("expected")));}
            plans.add(new ResearchLab.Experiment(x.getString("id"),x.getInt("revision"),x.getLong("timestamp"),x.getString("profile"),
                x.getString("script"),x.getString("hypothesis"),x.getString("context"),steps));
        }
        for(int i=0;i<o.length();i++){
            JSONObject x=o.getJSONObject(i); observations.add(new ResearchLab.Observation(x.getString("id"),x.getInt("revision"),x.getLong("timestamp"),
                x.getString("experiment"),x.getInt("experiment_revision"),x.getString("observed"),ResearchLab.SourceKind.valueOf(x.getString("source")),
                x.getString("reference"),ResearchLab.Confidence.valueOf(x.getString("confidence")),ResearchLab.Result.valueOf(x.getString("result"))));
        }
        return new ResearchLab.Journal(plans,observations);
    }
    private ResearchLabStore(){}
}
