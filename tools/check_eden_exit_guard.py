"""Replay EdenExit.GUARD offline. All Android commands and process reads are mocks."""
from pathlib import Path
from textwrap import dedent
from subprocess import run
s=(Path(__file__).resolve().parents[1]/'app/src/main/java/local/yueban/independent/EdenExit.java').read_text()
guard=dedent(s.split('String GUARD="""')[1].split('"""')[0]).strip().replace('%PID%','14802').replace('%MIN%','1797574434').replace('%MAX%','1797574448')
head="""
am(){ echo "$user"; }
pidof(){ echo "$pid"; }
dumpsys(){
 case "$2" in
 activities) echo "$screens";;
 services) echo "$services";;
 processes) echo "$state";;
 *) return 1;;
 esac
}
cmd(){ echo KILL; }
getprop(){ case "$1" in ro.product.model) echo "$model";; ro.build.version.sdk) echo "$sdk";; *) return 1;; esac; }
cat(){ [ "$1" = "/proc/14802/oom_score_adj" ] && echo "$adj"; }
stat(){ if [ "$2" = %s ]; then echo "${size:-0}"; else echo "$stamp"; fi; }
awk(){ if [ "$2" = /sdcard/Android/data/dev.eden.eden_emulator/files/log/eden_log.txt ]; then
 echo "$log" | /usr/bin/awk "$1"; else /usr/bin/awk "$@"; fi; }
tail(){ if [ "$1" = "-24" ]; then echo "$markers"; else /usr/bin/tail "$@"; fi; }
"""
base=dict(model='SM-F731N',sdk='37',adj='850',user='0',pid='14802',screens='topResumedActivity=ActivityRecord{50281997 u0 local.yueban.android/local.yueban.independent.HomeActivity t2586}',services='ACTIVITY MANAGER SERVICES (dumpsys activity services)\n  (nothing)',state='  *APP* UID 10041 ProcessRecord{c40d45d 14802:dev.eden.eden_emulator/u0a41}\n    cached=true empty=false\n    isPendingFreeze=false isFrozen=true')
def test(name,expect=False,**changes):
 r=run(['/bin/sh','-c',head+guard+' && cmd activity kill --user 0 dev.eden.eden_emulator'],env={**base,**changes,'PATH':'/bin:/usr/bin'},capture_output=True,text=True)
 if r.stdout != ('ready\nKILL\n' if expect else '') or r.stderr or (r.returncode==0)!=expect: raise AssertionError((name,r.stdout,r.stderr))
 print(name,'PASS')
test('confirmed',expect=True)
test('foreground',screens='Eden')
test('paused',screens=base['screens']+'\n * Hist #0: ActivityRecord{2980672 u0 dev.eden.eden_emulator/org.yuzu.yuzu_emu.activities.EmulationActivity t2595}')
test('other-display',screens=base['screens']+'\n mPausedActivity=ActivityRecord{123 u0 dev.eden.eden_emulator/.MainActivity t2596}')
test('second-process',state=base['state']+'\n  *APP* UID 10041 ProcessRecord{aaaa}')
test('wrong-user',user='10')
test('no-pid',pid='')
test('restarted',pid='14803')
test('active-service',services='ServiceRecord{abc}')
test('no-service-dump',services='')
test('no-state',state='')
test('not-cached',state=base['state'].replace('cached=true','cached=false'))
test('not-frozen',state=base['state'].replace('isFrozen=true','isFrozen=false'))
test('pid-mismatch',state=base['state'].replace('14802','14803'))
test('other-package',state=base['state'].replace('eden_emulator','eden'))

pending=base['state'].replace('isPendingFreeze=false isFrozen=true','isFreezeExempt=false isPendingFreeze=true isFrozen=false')
audio='~OboeSinkStream: Destroyed Oboe stream'
gpu='SerializeVulkanPipelineCache: Vulkan driver pipelines cached at:'
valid=audio+chr(10)+gpu
test('pending-with-teardown',expect=True,state=pending,stamp='1797574441',markers=valid)
test('pending-stale',state=pending,stamp='1797574410',markers=valid)
test('pending-future',state=pending,stamp='1797574450',markers=valid)
test('pending-reversed',state=pending,stamp='1797574441',markers=gpu+chr(10)+audio)
test('pending-no-audio',state=pending,stamp='1797574441',markers=gpu)
test('pending-no-gpu',state=pending,stamp='1797574441',markers=audio)
test('pending-exempt',state=pending.replace('Exempt=false','Exempt=true'),stamp='1797574441',markers=valid)
test('pending-paused',state=pending,stamp='1797574441',markers=valid,screens=base['screens']+' ActivityRecord{123 u0 dev.eden.eden_emulator/.MainActivity t2596}')

# SM-F731N, SDK 37, after the activity finished normally and Eden closed audio and GPU.
line='    curProcState=18 mRepProcState=18 setProcState=18 lastStateTime=-18s974ms'
observed=pending.replace('    cached=true',line+'\n    cached=false')
def replay(name,expect=False,**changes):
    args=dict(state=observed,stamp='1797574441',markers=valid)
    test('731N-'+name,expect,**{**args,**changes})

replay('idle',True)
replay('other-model',model='SM-F731B')
replay('other-sdk',sdk='36')
replay('missing-state',state=observed.replace(line,''))
for key in ('curProcState','mRepProcState','setProcState'):
    replay(key,state=observed.replace(key+'=18',key+'=2'))
replay('adj-foreground',adj='0')
replay('adj-missing',adj='')
replay('adj-different',adj='851')
replay('missing-flag',state=observed.replace('cached=false',''))
replay('not-pending',state=observed.replace('PendingFreeze=true','PendingFreeze=false'))
replay('exempt',state=observed.replace('Exempt=false','Exempt=true'))
replay('frozen-without-teardown',state=observed.replace('PendingFreeze=true isFrozen=false','PendingFreeze=false isFrozen=true'),markers='')
replay('stale',stamp='1797574410')
replay('future',stamp='1797574450')
replay('no-audio',markers=gpu)
replay('no-gpu',markers=audio)
replay('reversed',markers=gpu+'\n'+audio)
replay('service',services='ServiceRecord{abc}')
replay('paused',screens=base['screens']+' ActivityRecord{123 u0 dev.eden.eden_emulator/.MainActivity t2596}')
replay('foreground',screens='Eden')
replay('restarted',pid='14803')
replay('another-process',state=observed+'\n  *APP* UID 10041 ProcessRecord{aaaa}')

# A long visit to another emulator allows the freeze to finish.
frozen=observed.replace('PendingFreeze=true isFrozen=false','PendingFreeze=false isFrozen=true')
replay('mixed-frozen',True,state=frozen)
replay('mixed-wrong-adj',state=frozen,adj='0')
replay('mixed-wrong-model',state=frozen,model='SM-F731B')
replay('mixed-reverse',state=frozen,markers=gpu+'\n'+audio)
replay('mixed-resumed',state=frozen,screens=base['screens']+' ActivityRecord{123 u0 dev.eden.eden_emulator/.MainActivity t2596}')
replay('mixed-no-audio',state=frozen,markers=gpu)
replay('mixed-service',state=frozen,services='ServiceRecord{abc}')
replay('mixed-exempt',state=frozen.replace('Exempt=false','Exempt=true'))
replay('mixed-stale',state=frozen,stamp='1797574410')

# 214 trace: no stream markers led to indefinite retries. Only the explicit
# second guard has a finish time, supplied after the exact stop event matches.
backend='Auto-selecting the oboe backend'
userClock='SetUserSystemClockContext: called'
networkClock='SetNetworkSystemClockContext: called'
quiet='\n'.join([backend,gpu,userClock,networkClock,gpu,'end'])
def silent(name,expected='',**changes):
    env=dict(base,state=frozen,stamp='1797574441',markers=quiet,log=quiet,size='30382',PATH='/bin:/usr/bin')
    finish=changes.pop('finish','1797574441')
    cmd=guard.replace('silentFinish=0','silentFinish='+finish)
    r=run(['/bin/sh','-c',head+cmd+' && cmd activity kill --user 0 dev.eden.eden_emulator'],env={**env,**changes},capture_output=True,text=True)
    assert r.stdout.strip()==expected and not r.stderr and (r.returncode==0)==('KILL' in expected),(name,r.stdout,r.stderr)
    print('silent-'+name,'PASS')
silent('requires-stop','verify-stop',finish='0')
silent('verified','ready\nKILL')
silent('clock-drift',stamp='1797574439')
silent('future',stamp='1797574443')
silent('audio-open',log='Opened Oboe stream\n'+quiet)
silent('audio-torn-down',log=audio+'\n'+quiet)
silent('wrong-backend',log=quiet.replace(backend,''))
silent('no-settings',log=quiet.replace(userClock,''))
silent('missing-network',log=quiet.replace(networkClock,''))
silent('startup-only',log='\n'.join([backend,gpu,userClock,networkClock]))
silent('wrong-order',log='\n'.join([backend,networkClock,userClock,gpu]))
silent('trailing-events',log=quiet+'\nmore')
silent('huge-log',size='4194305')
silent('empty',size='0')
silent('not-frozen',state=observed)
silent('wrong-state',state=base['state'])
silent('exempt',state=frozen.replace('Exempt=false','Exempt=true'))
silent('restarted',pid='14803')
silent('running-service',services='active')
silent('other-model',model='SM-F731B')
silent('other-sdk',sdk='36')
silent('another-user',user='10')
silent('paused-game',screens=base['screens']+' ActivityRecord{123 u0 dev.eden.eden_emulator/.MainActivity t2596}')
