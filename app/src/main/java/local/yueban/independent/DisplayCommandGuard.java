package local.yueban.independent;

/** Final, read-only display check in the same transport request as the command. */
final class DisplayCommandGuard {
    private DisplayCommandGuard() {}

    // Check the requested roles from one fresh shell snapshot. Do not use an
    // editable name as a type, accept duplicate IDs, or stop a producer early.
    static String screens(int panel,int id,boolean requireSource){
        if(panel<0 || id<=0 || panel==id)return "false";
        return "cmd display get-displays | awk '"+"""
            /^Display id [0-9]+:/ {
              if(seen[$3]++ || $3 !~ /^(0|[1-9][0-9]*):$/)bad=1
              row=$0
              sub(/^Display id [0-9]+: (DisplayInfo[{]"[^"]*", )?/,"",row)
              if(row~/^DisplayInfo[{]"/){bad=1;next}
              gsub(/"[^"]*"/,"",row)
              if(split(row,parts,/(^|, )type /)!=2){bad=1;next}
              # Independent input needs two live windows. A Samsung mirror
              # may have an OFF logical sink while its source is visible.
              if(!%SOURCE% && ($3=="%PANEL%:" || $3=="%ID%:")){
                if(split(row,power,/(^|, )state /)!=2 || power[2]!~/^ON([,}]|$)/)bad=1
              }
              kind=parts[2];sub(/[,}].*/,"",kind)
              if(kind=="INTERNAL" || kind=="BUILT_IN"){
                if($3=="%PANEL%:")panel++
                else if($3=="0:")primary++
                else if(%SOURCE%)bad=1
              }else if(kind=="EXTERNAL" || kind=="HDMI"){
                wired++
                if(index($0,"Display id %ID%:")==1)target++
              }else if(kind!="WIFI" && kind!="OVERLAY" && kind!="VIRTUAL")bad=1
            }
            END{exit !(!bad && (!%SOURCE% || primary==1) && panel==1 && wired==1 && target==1)}
            """.replace("%ID%",Integer.toString(id)).replace("%PANEL%",Integer.toString(panel))
                    .replace("%SOURCE%",requireSource?"1":"0")+"'";
    }
}
