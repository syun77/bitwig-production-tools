package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

/** All document references stay inside readProject. A session binds to the underlying
 * document/track/device identities, not the transient API wrappers or display names. */
final class MixModel {
    static final String API = "com.bitwig.extension.api.project.";
    private final BitwigArrangementReader reader;
    private final BitwigApiFacade facade;
    MixModel(BitwigArrangementReader reader,BitwigApiFacade facade) {
        this.reader=reader;
        this.facade=facade;
    }

    record State(String name,List<java.lang.ref.WeakReference<Object>> objects,List<String> deviceNames,Map<String,Double> values,
                 Map<String,List<Map<String,Object>>> automation) {
        State(String name,List<java.lang.ref.WeakReference<Object>> objects,List<String> deviceNames,Map<String,Double> values) {
            this(name,objects,deviceNames,values,Map.of());
        }

        void checkAnalysis(int track, State after) {
            check(after);
            var keys = new LinkedHashSet<>(values.keySet());
            keys.addAll(after.values.keySet());
            for (String key : keys) {
                Double before = values.get(key), now = after.values.get(key);
                boolean automated = automation.containsKey(key);
                if (before == null || now == null || !Objects.equals(automation.get(key), after.automation.get(key))
                        || (!automated && !close(before,now))) {
                    throw invalid("Settings changed during analysis: track " + track + " (" + name + "), " + key
                        + " " + before + " -> " + now + (automated || after.automation.containsKey(key) ? " (automation)" : ""));
                }
            }
        }

        void check(State now) {
            require(name.equals(now.name) && objects.size()==now.objects.size(),"Track or chain changed");
            for(int i=0;i<objects.size();i++) {
                Object ref=now.objects.get(i).get();
                require(ref!=null && objects.get(i).refersTo(ref),"Project, track or device changed");
            }
        }
    }
    // Host dB conversion may overshoot a fader endpoint by one ULP.
    static double faderDb(double value) {
        if(value==Math.nextUp(6.0)) return 6.0;
        if(value==Math.nextDown(-100.0)) return -100.0;
        return value;
    }
    record Slot(Object target,BitwigNativeParameter nativeParam,Class<?> unit,Object db) {
        double read() throws ReflectiveOperationException {
            if (nativeParam!=null) return nativeParam.value();
            if (unit!=null) return faderDb(doubleValue(invoke(target,"getValue",new Class<?>[]{unit},db)));
            return doubleValue(invoke(target,"getValue"));
        }
        void validate(double x) throws ReflectiveOperationException {
            require(Double.isFinite(x) && (nativeParam!=null ? nativeParam.accepts(x) :
                unit!=null ? x>=-100 && x<=6 : x>=0 && x<=1),"Out-of-range value");
            require(!NativeDeviceParameters.automated(nativeParam!=null?nativeParam.atom():invoke(target,"getTarget")),
                "Automated control");
        }
        void set(double x,ClassLoader loader) throws ReflectiveOperationException {
            if(nativeParam!=null) nativeParam.set(x,loader.loadClass("com.bitwig.ramona.core.nFb"),
                loader.loadClass("GGv").getField("DkT").get(null));
            else if(unit!=null) invoke(target,"setValue",new Class<?>[]{double.class,unit},x,db);
            else invoke(target,"setValue",new Class<?>[]{Double.class},x);
        }
    }
    static List<Object> tracks(Object project,Class<?> group,String name) throws ReflectiveOperationException {
        BitwigFm4.requireProject(project,name,"mix");
        var tracks=new ArrayList<Object>();
        collectArrangerTracks(invoke(project,"getTrackGroup"),group,tracks);
        return tracks;
    }
    static Object track(List<Object> tracks,Class<?> group,int i) throws ReflectiveOperationException {
        require(i>=0 && i<tracks.size() && !group.isInstance(tracks.get(i)),"Expected a non-group arranger track");
        return invoke(tracks.get(i),"asTrack");
    }
    State access(String projectName,int index,State expected,Map<String,Double> edits,boolean write) {
        return access(projectName,index,expected,edits,write,false);
    }
    State access(String projectName,int index,State expected,Map<String,Double> edits,boolean write,boolean analysis) {
        return reader.readProject("mix",(project,note,group)->{
            var tracks=tracks(project,group,projectName);
            Object t=track(tracks,group,index);
            ClassLoader loader=project.getClass().getClassLoader();
            Class<?> unit=loader.loadClass(API+"parameter.Unit");
            Object mixer=invoke(t,"mixer");
            var refs=new ArrayList<java.lang.ref.WeakReference<Object>>();
            refs.add(new java.lang.ref.WeakReference<>(invoke(project,"getTarget")));
            refs.add(new java.lang.ref.WeakReference<>(invoke(t,"getTarget")));
            var slots=new LinkedHashMap<String,Slot>();
            slots.put("volume_db",new Slot(invoke(mixer,"getVolume"),null,unit,unit.getField("DECIBEL").get(null)));
            Object pan=invoke(invoke(mixer,"getPan"),"getTarget");
            slots.put("pan",new Slot(null,new BitwigNativeParameter(pan,false,-1,1),null,null));
            Object mute=invoke(invoke(mixer,"getMute"),"getTarget");
            slots.put("mute",new Slot(null,new BitwigNativeParameter(mute,true,0,1),null,null));
            var devices=asList(invoke(invoke(t,"deviceChain"),"getDevices"));
            var names=new ArrayList<String>();
            for(int i=0;i<devices.size();i++) {
                Object device=invoke(devices.get(i),"getTarget");
                refs.add(new java.lang.ref.WeakReference<>(device));
                String title=Objects.toString(invoke(devices.get(i),"getDisplayName"),"");
                names.add(title.isBlank()?String.valueOf(invoke(device,"aG_")):title);
                String prefix="device/"+i+"/";
                Object enabled=invoke(invoke(devices.get(i),"getEnabled"),"getTarget");
                slots.put(prefix+"enabled",new Slot(null,new BitwigNativeParameter(enabled,true,0,1),null,null));
                if(loader.loadClass("com.bitwig.flt.document.core.master.device.ahC").isInstance(device)) {
                    NativeDeviceParameters.parameters(device,loader).forEach((key,p)->
                        slots.put(prefix+key,new Slot(null,p,null,null)));
                } else if(BitwigPluginParameters.isPlugin(loader,device)) {
                    var scan=SynthParameters.readExternal(project,group,projectName,index,i,"mix",null);
                    scan.parameters().forEach((key,p)->{
                        if(!Dens8Bridge.reserved(scan.raw().get(key).name()))
                            slots.put(prefix+key,new Slot(p,null,null,null));
                    });
                }
            }
            var values=new LinkedHashMap<String,Double>();
            for(var entry:slots.entrySet()) {
                double x=entry.getValue().read();
                if(Double.isFinite(x)) values.put(entry.getKey(),x);
            }
            // Compare automation data instead of the instantaneous playback value on device lanes.
            var automation = new LinkedHashMap<String,List<Map<String,Object>>>();
            if (analysis) for (var entry : slots.entrySet()) {
                String key = entry.getKey();
                if (!key.startsWith("device/") || key.endsWith("/enabled")) continue;
                Slot slot = entry.getValue();
                var param = slot.nativeParam();
                Object atom = param == null ? invoke(slot.target(),"getTarget") : param.atom();
                if (!NativeDeviceParameters.automated(atom)) continue;
                boolean discrete = param != null && (param.toggle() || param.labels() != null);
                var points = new BitwigTrackAutomation.Lane(atom,loader,discrete).readPoints(null);
                if (!points.isEmpty()) automation.put(key,points);
            }
            var state=new State((String)invoke(t,"getTitle"),refs,names,values,automation);
            if(expected!=null) expected.check(state);
            for(var edit:edits.entrySet()) {
                String key=edit.getKey();
                require(values.containsKey(key) && expected.values.containsKey(key)
                    && close(values.get(key),expected.values.get(key)),"Missing or changed control: "+key);
                slots.get(key).validate(edit.getValue());
                slots.get(key).validate(values.get(key));
            }
            if(write && !edits.isEmpty()) modifyProject(project,()->{
                require(!facade.synthWriteBlocked(),"Stop playback, recording and automation writing");
                for(var edit:edits.entrySet()) slots.get(edit.getKey()).set(edit.getValue(),loader);
                return true;
            });
            return state;
        });
    }

    Map<String,Object> sidechain(String name,int track,int device,int source,boolean pre,boolean clear,boolean dry) {
        return reader.readProject("sidechain_configure",(project,note,group)->{
            var all=tracks(project,group,name);
            Object target=track(all,group,track);
            require(clear || track!=source,"Sidechain source must differ from destination");
            Object src=clear?null:track(all,group,source);
            Object route=clear?null:invoke(src,pre?"preFader":"postFader");
            var devices=asList(invoke(invoke(target,"deviceChain"),"getDevices"));
            require(device>=0 && device<devices.size(),"Insert Dynamics or Compressor+ first");
            Object raw=invoke(devices.get(device),"getTarget");
            ClassLoader loader=project.getClass().getClassLoader();
            require(loader.loadClass("com.bitwig.flt.document.core.master.device.ahC").isInstance(raw),"Expected native device");
            Class<?> type=loader.loadClass("qZ");
            var components=asList(invoke(invoke(raw,"Snn"),"Pc")).stream().filter(type::isInstance).toList();
            require(components.size()==1,"Expected one sidechain input, found "+components.size());
            Object atom=components.getFirst();
            Object selector=invoke(atom,"xMX");
            Object old=invoke(selector,"JN");
            Object wanted=clear?null:invoke(route,"getTarget");
            if(!dry && !Objects.equals(old,wanted)) modifyProject(project,()->{
                require(!facade.synthWriteBlocked(),"Stop transport and automation writing");
                Object wrapper=loader.loadClass("com.bitwig.flt.document.api.document.ApiSidechainRoutingComponent")
                    .getConstructor(type).newInstance(atom);
                invoke(wrapper,"setSource",new Class<?>[]{loader.loadClass(API+"routing.Source")},route);
                if(!Objects.equals(wanted,invoke(selector,"JN"))) {
                    invoke(selector,"DkT",new Class<?>[]{loader.loadClass("ctd")},old);
                    throw invalid("Routing readback mismatch");
                }
                return true;
            });
            return Map.of("track_name",invoke(target,"getTitle"),"device_name",invoke(raw,"aG_"),
                "source",clear?"disconnected":invoke(src,"getTitle"),"pre_fader",pre,"dry_run",dry,
                "verified",Objects.equals(wanted,invoke(selector,"JN")),"previously_connected",old!=null);
        });
    }
}
