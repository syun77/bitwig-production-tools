package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

/** Keep project versions beside the original to preserve relative sample references. */
final class MixVersions {
    static Path version(Path source,String name) {
        require(name.matches("[\\p{L}\\p{N} _.-]{1,80}") && !name.isBlank() && name.equals(name.strip()),
            "Use a short snapshot name without path separators");
        return source.resolveSibling(source.getFileName().toString().replaceFirst("\\.bwproject$","")+" - Mix - "+name+".bwproject");
    }

    static Map<String,Object> run(ProjectAssets project,BitwigApiFacade api,Map<String,Object> args) throws Exception {
        Path source=project.project(args);
        String action=text(args,"action");
        if(action.equals("list")) {
            String prefix=project.name()+" - Mix - ";
            try(var paths=Files.list(source.getParent())) {
                return Map.of("snapshots",paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                    .map(p->p.getFileName().toString()).filter(n->n.startsWith(prefix) && n.endsWith(".bwproject"))
                    .map(n->n.substring(prefix.length(),n.length()-10)).sorted().toList());
            }
        }
        boolean dry=flag(args,"dry_run",true);
        Path saved=version(source,text(args,"name"));
        boolean restore=action.equals("restore");
        require(restore || action.equals("save"),"Expected list, save or restore");
        Path dest=restore?MasterAudio.fresh(text(args,"output_path")):MasterAudio.fresh(saved.toString());
        require(Files.isSameFile(dest.getParent(),source.getParent()) && dest.getFileName().toString().endsWith(".bwproject"),
            "Choose a new .bwproject in the same directory");
        Path from=restore?saved:source;
        require(Files.isRegularFile(from,LinkOption.NOFOLLOW_LINKS),"Missing version");
        var result=new LinkedHashMap<String,Object>();
        result.put("dry_run",dry);
        result.put("source",from.toString());
        result.put("output_path",dest.toString());
        result.put("scope","Last saved project including automation and devices. External samples remain linked.");
        if(!dry) {
            require(!api.synthWriteBlocked(),"Stop playback and recording first");
            Files.copy(from,dest);
            require(Files.mismatch(from,dest)==-1,"Project changed while copying. Check the new file");
            if(restore) result.put("open",project.reader().manageProjectFile(project.name(),"open",dest));
        }
        return result;
    }
}
