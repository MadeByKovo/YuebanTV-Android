// Run with node tools/test_wallpaper_upload.js [APK [MOV MP4]]. No network access.
const assert = require('node:assert/strict');
const fs = require('node:fs'), vm = require('node:vm'), path = require('node:path');
const apk = process.argv[2], MiB = 1024**2, GB = 1024*MiB;
function asset(name) {
  return apk ? require('node:child_process').execFileSync('unzip',['-p',apk,'assets/'+name],{encoding:'utf8',maxBuffer:8*MiB})
    : fs.readFileSync(path.join(__dirname,'../app/src/main/assets/',name),'utf8');
}
let tests=0;
for (const remote of [false,true]) {
  const html=asset(remote?'phone-remote.html':'wallpaper-upload.html');
  const input=html.match(new RegExp('id="'+(remote?'wallFile':'picture')+'"[^>]+accept="([^"]+)"'))[1].split(',');
  for(const accept of ['image/*','video/mp4','.mp4','video/quicktime','.mov']) assert(input.includes(accept),accept);
  const script = remote ? html.slice(html.indexOf('function wallVideoName('), html.indexOf("el('cityForm').onsubmit"))
    : html.split('<script>')[1].split('</script>')[0];
  function check(file,route,error,apply='0',expectedName=file.name) {
    const elements={}, el=id=>elements[id]??={}, requests=[];
    const message={}, send={}, picture={files:[file]};
    el('wallFile').files=[file];el('wallApply').value=apply;
    const env={picture,message,send,location:{hash:'#test'},el,connected:true,controller:'test',sessionGeneration:1,
      wallUpload:null,wallFile:null,wallControls(){},resetWallFile(){},wallpaperUuid:()=>'test-id',
      setWallPreview(){},wallpaperStatus(s){message.textContent=s},URL:{createObjectURL:()=>''},
      XMLHttpRequest:class {
        upload={};headers={};
        open(method,url){assert.equal(method,'POST');this.url=url}
        setRequestHeader(name,value){this.headers[name]=value}
        send(body){assert.equal(body,file);requests.push(this)}
      }};
    vm.runInNewContext(script,env);
    if(remote){el('wallFile').onchange();el('wallSend').onclick()} else send.onclick();
    if(error){
      assert.equal(requests.length,0);assert.match(message.textContent,error);
    }else{
      assert.equal(requests.length,1);
      const req=requests[0];
      assert.equal(req.url,route==='video'?'/api/wallpaper-video':remote?'/api/wallpaperUpload':'/api/wallpaper');
      assert.equal(req.headers.Authorization,'Bearer test');
      if(route==='video') assert.equal(decodeURIComponent(req.headers['X-Wallpaper-Name']),expectedName);
      if(remote){
        assert.equal(req.headers['X-Wallpaper-Apply'],apply);
        assert.equal(req.headers['X-Wallpaper-Id'],'test-id');
        assert.equal(el('wallFit').hidden,route==='video');
      }
    }
    tests++;
  }
  for(const [name,type] of [['1267_raw.mov','video/quicktime'],['旅行.MOV',''],['A.MoV','application/octet-stream'],
    ['clip.mp4','video/mp4'],['clip.MP4',''],['clip.mov','video/mp4']]) {
    check({name,type,size:77_191_349},'video',null,'1');
    check({name,type,size:GB},'video');
    check({name,type,size:GB+1},null,/1 GB/);
  }
  for(const type of ['video/quicktime','VIDEO/QUICKTIME','video/x-quicktime','video/mov'])
    check({name:'clip',type,size:GB},'video',null,'0','clip.mov');
  for(const type of ['png','gif']){
    const file={name:'a.'+type,type:'image/'+type,size:20*MiB};
    check(file,'image');check({...file,size:file.size+1},null,/20 MB/);
  }
  check({name:'clip.mov',type:'video/quicktime',size:0},null,/空|1 GB/);
  check({name:'clip.webm',type:'video/webm',size:70*MiB},null,/MP4.*MOV/);
  for (const file of process.argv.slice(3)) {
    const data=fs.readFileSync(file);
    check(new (require('node:buffer').File)([data],path.basename(file),{type:/mov$/i.test(file)?'video/quicktime':'video/mp4'}),'video',null,'1');
  }
  console.log(remote?'phone-remote':'wallpaper-upload','PASS');
}
console.log('PASS',tests);
