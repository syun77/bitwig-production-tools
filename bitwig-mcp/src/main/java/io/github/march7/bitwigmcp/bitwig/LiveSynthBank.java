package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

/** Each bank slot is also an independent device_chain_restore directory. */
record LiveSynthBank(Production host,Production.Job job) {
    record Slot(String name,String role,SynthPlugin synth,int devices) {}
    record Manifest(int version,String name,String genre,List<Slot> slots) {}
    private static final JsonMapper JSON=JsonMapper.shared();
    static Path directory(Path root,int i) { return root.resolve("%03d".formatted(i)); }

    static Manifest load(Path dir,int count) throws Exception {
        Path file=dir.resolve("bank.json");
        require(dir.isAbsolute() && Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) &&
            Files.size(file)<=262144,"Expected a complete local bank");
        var bank=JSON.readValue(Files.readString(file),Manifest.class);
        require(bank!=null && bank.version==1 && bank.slots!=null && bank.slots.size()==count,
            "Bank version or destination count mismatch");
        for(int i=0;i<count;i++) {
            var slot=bank.slots.get(i);
            Path path=directory(dir,i);
            require(slot!=null && slot.synth!=null && Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS) &&
                BitwigPresetExport.checkChain(path).length==slot.devices,"Invalid chain slot "+i);
        }
        return bank;
    }

    private void guard(String name) {
        job.check();
        require(name.equals(host.api.getProjectName()) && host.api.isAudioEngineActive() && !host.api.synthWriteBlocked(),
            "Check project and stop transport, recording and automation write");
    }

    private SynthPlugin instrument(Object doc,Class<?> group,String name,int track,MixModel.State state)
            throws ReflectiveOperationException {
        var scan=SynthParameters.readExternal(doc,group,name,track,0,"synth_bank_capture",null);
        require(state.objects().get(0).refersTo(scan.project()) && state.objects().get(1).refersTo(scan.track())
            && state.objects().get(2).refersTo(scan.device()),"Capture target changed");
        require(DeviceReadiness.mapped(new SynthEdits.Address(name,track,0),scan),"Wait for instrument parameters");
        return SynthProfile.identify(scan);
    }

    Map<String,Object> run(Map<String,Object> args,boolean restore) throws Exception {
        String project=text(args,"project_name");
        guard(project);
        var tracks=Production.indices(args,"tracks");
        job.total=tracks.size();
        boolean dry=flag(args,"dry_run",true);
        Path root=restore?Path.of(text(args,"directory")):MasterAudio.fresh(text(args,"output_dir"));
        var states=new ArrayList<MixModel.State>();
        var targets=new ArrayList<BitwigPresetExport.Target>();
        Manifest bank;
        if(restore) {
            bank=load(root,tracks.size());
            for(int i:tracks) targets.add(host.exporter.target(project,i,false));
        } else {
            var slots=new ArrayList<Slot>();
            boolean fx=flag(args,"include_fx",false);
            List<?> roles=args.containsKey("roles")?(List<?>)args.get("roles"):null;
            require(roles==null || roles.size()==tracks.size(),"One role per track");
            for(int i:tracks) {
                guard(project);
                var state=host.model.access(project,i,null,Map.of(),false);
                int count=fx?state.deviceNames().size():1;
                require(!state.deviceNames().isEmpty() && count<=64,"Expected synth first and up to 64 devices");
                var synth=host.reader.readProject("synth_bank_capture",(doc,n,g)->instrument(doc,g,project,i,state));
                String role=roles==null?state.name():SynthBank.safe((String)roles.get(slots.size()));
                slots.add(new Slot(state.name(),role,synth,count));
                states.add(state);
            }
            bank=new Manifest(1,SynthBank.safe(text(args,"name")),args.containsKey("genre")?text(args,"genre"):"",slots);
        }
        var output=new LinkedHashMap<String,Object>();
        output.put("directory",root.toString());
        output.put("bank",bank);
        output.put("tracks",tracks);
        output.put("dry_run",dry);
        if(dry) return output;
        if(!restore) Files.createDirectory(root);
        var completed=new ArrayList<Integer>();
        for(int k=0;k<tracks.size();k++) {
            int i=tracks.get(k);
            Path path=directory(root,k);
            guard(project);
            try {
                if(restore) {
                    host.exporter.restoreChain(project,i,path,host.api,targets.get(k));
                    SynthPlugin product=bank.slots.get(k).synth;
                    String id=host.reader.readProject("synth_bank_restore",(doc,n,g)->
                        SynthParameters.read(doc,g,project,i,0,"synth_bank_restore",product).pluginId());
                    var readiness=DeviceReadiness.await(host.reader,project,i,0,id,System.nanoTime()+15_000_000_000L);
                    require(Boolean.TRUE.equals(readiness.get("ready")),"Chain inserted but loading unconfirmed. Inspect before retry.");
                } else save(project,i,states.get(k),path,bank.slots.get(k).devices);
            } catch(Exception failure) {
                throw invalid("Completed tracks "+completed+", failed track "+i+": "+failure.getMessage());
            }
            completed.add(i);
            job.done++;
        }
        if(!restore) Files.writeString(root.resolve("bank.json"),JSON.writeValueAsString(bank),StandardOpenOption.CREATE_NEW);
        output.put("completed_tracks",completed);
        return output;
    }

    private void save(String name,int track,MixModel.State state,Path dir,int count) throws Exception {
        Files.createDirectory(dir);
        var entries=new ArrayList<BitwigPresetExport.ChainEntry>();
        for(int i=0;i<count;i++) {
            guard(name);
            host.model.access(name,track,state,Map.of(),false);
            host.exporter.saveDevice(name,track,i,dir.resolve("%03d.bwpreset".formatted(i)),
                (doc,g)->instrument(doc,g,name,track,state));
            entries.add(new BitwigPresetExport.ChainEntry(state.deviceNames().get(i),state.values().get("device/"+i+"/enabled")==1));
        }
        require(state.values().equals(host.model.access(name,track,state,Map.of(),false).values()),"Capture settings changed");
        Files.writeString(dir.resolve("chain.json"),JSON.writeValueAsString(entries),StandardOpenOption.CREATE_NEW);
    }
}
