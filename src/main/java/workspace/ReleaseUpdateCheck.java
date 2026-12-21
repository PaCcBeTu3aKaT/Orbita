package workspace;

import java.util.*;

/** Public release metadata only. A matching filename is not a trusted package. */
final class ReleaseUpdateCheck {
    static String channelFor(String build){
        return build.endsWith("-dev")?"preview":"stable";
    }
    record Candidate(String version,GitHubClient.Asset asset){}
    static Optional<Candidate> find(List<GitHubClient.Release> releases,String current,String channel,String platform){
        if(!Set.of("preview","stable").contains(channel))throw new IllegalArgumentException("Канал обновлений");
        Candidate best=null;
        for(var release:releases){
            String tag=release.tag();
            if(tag==null)continue;
            String version=tag.startsWith("v")?tag.substring(1):tag;
            try{if(!ReleasePackages.newer(version,current))continue;}catch(IllegalArgumentException ex){continue;}
            String expected="orbita-"+version+"-"+platform+"-"+channel+".zip";
            var matching=release.assets().stream().filter(a->expected.equals(a.name())&&a.size()>0&&a.size()<=512L*1024*1024).toList();
            if(matching.size()!=1)continue;
            if(best==null||ReleasePackages.compareVersion(version,best.version())>0)best=new Candidate(version,matching.getFirst());
        }
        return Optional.ofNullable(best);
    }
}
