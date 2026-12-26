// Rebuild the original block models and pixel textures with node tools/console.mjs.
import { deflateSync } from 'node:zlib'
import { mkdirSync, writeFileSync } from 'node:fs'
const base = new URL('../common/src/main/resources/assets/sortie/',import.meta.url)
mkdirSync(new URL('textures/block/',base),{recursive:true})
const json=(path,data)=>writeFileSync(new URL(path+'.json',base),JSON.stringify(data,null,1)+'\n')
function u32(value){let buf=Buffer.alloc(4);buf.writeUInt32BE(value>>>0);return buf}
function chunk(tag,src){
  let data=Buffer.concat([Buffer.from(tag),src]),crc=-1
  for(let b of data){
    crc^=b
    for(let i=0;i<8;i++)crc=(crc>>>1)^((crc&1)?0xedb88320:0)
  }
  return Buffer.concat([u32(src.length),data,u32(~crc)])
}
function tile(name,n,shade,skin=false,opacity=255){
  // Keep a pixel-art scale consistent with the block grid. The control screen
  // uses a denser tile so the plane silhouette and labels stay readable.
  const design=n
  n=Math.min(n, /^(screen|input|louvre)/.test(name)?64:/^portal|^jamb/.test(name)?64:32)
  const sample=(fn,x,y)=>fn(Math.floor(x*design/n),Math.floor(y*design/n))
  const data=Buffer.alloc((n*4+1)*n)
  for(let y=0;y<n;y++)for(let x=0;x<n;x++){let c=sample(shade,x,y);data.writeUInt32BE(c==null?0:c*256+(typeof opacity==='function'?sample(opacity,x,y):opacity),y*(n*4+1)+1+x*4)}
  writeFileSync(new URL('textures/block/'+name+'.png',base),Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',Buffer.concat([u32(n),u32(n),Buffer.from([8,6,0,0,0])])),chunk('IDAT',deflateSync(data)),chunk('IEND',Buffer.alloc(0))]))
}
// The instrument has a laminated monochrome display. All markings belong to
// the aircraft plan, the crosshair, the trim scale or the three status bars.
const paints={iron:0x666f70,white:0xb9bcb4,case:0x485051,black:0x23292c,rim:0x949c9a,amber:0xc2a26a,ice:0xb4c8c4,red:0x9d6052,
  nickel:0xb2b9b7,edge:0xd2d6d0,blueglass:0x637a81,dark:0x323c40,olive:0x797e71,stone:0x939897,cream:0xd6cfb9,boot:0x242c30}
const tint=(color,n)=>color+Math.round(n)*0x010101
for(let [key,color] of Object.entries(paints)){
  tile(key,128,(x,y)=>{
    let v=6-13*y/128+2*Math.cos(Math.PI*2*x/128)
    const metal=key==='nickel'||key==='rim'||key==='iron'
    if(metal)v+=Math.exp(-Math.pow((y-32)/18,2))*12
    return tint(color,v+(x<2||y<2?6:y>=125?-7:0))
  })
  tile(key+'_s',16,()=>(['nickel','rim','iron'].includes(key)?0xc7e600:0x991000),false,0)
  tile(key+'_n',16,()=>0x8080ff)
}
tile('screen',256,(x,y)=>{
  const dx=Math.abs(x-103), rim=Math.min(x,y,255-x,255-y)
  if(rim<5)return 0x1d2629
  if(y<27||y>230){
    if(y>=13&&y<19&&((x>14&&x<63)||(x>=218&&x<=242)))return 0x8ca7a2
    return 0x303f41
  }
  if(x>198){
    if(x===200)return 0x748e8a
    for(let [row,n] of [[52,31],[101,21],[150,26]]){
      if(x>208&&x<=242){
        if(y>=row&&y<=row+5)return x<209+n?0xa8c1b8:0x536663
        if(y>=row+10&&y<=row+12)return 0x637b78
      }
    }
    if(y>192&&y<210&&x>=208&&x<243)return 0x9a957e
    return 0x223436
  }
  let q=(y-39)/166
  // Swept planform, canopy, trailing edges and twin fins.
  if(q>=0&&q<1){
    let fus=q<.24?3+q*33:q<.8?13:10
    let wing=dx<73&&y>=83+dx*.96&&y<150+dx*.25
    let tail=dx<36&&y>159+dx*.91&&y<196+dx*.21
    if(dx<4&&y>65&&y<86)return 0x58716e
    if(dx<fus||wing||tail||dx>13&&dx<19&&y>125&&y<203)return 0xc5d7cc
  }
  let radius=Math.hypot(dx,(y-128)*.77)
  if(Math.abs(radius-75)<1.1||x===103||y===128)return 0x637e7a
  return tint(0x25383a,7-10*y/256)
})
tile('input',128,(x,y)=>{
  if(x<4||x>123||y<6||y>121)return 0x252c2d
  let row=Math.floor((y-6)/23),u=(x-4+(row===2?4:0))%10,v=(y-6)%23
  if((u<2&&!(row===4&&x>33&&x<82))||v<5)return 0x20282b
  return v<8?0xa6aeab:row===0?0x596666:0x737e7b
})
tile('louvre',128,(x,y)=>x<6||x>121?0x404a4b:y%16<6?0x1b2427:y%16<9?0x6c7774:0x465051)
tile('stripe',128,(x,y)=>((x+Math.floor(y*.63))%56)<28?0xbaa171:0x454b49)
tile('window',128,(x,y)=>{
   const s=x+.57*y
   return tint(0x789497,(s>51&&s<66||s>70&&s<75||s>134&&s<168?33:0)+(1-y/127)*16)
})
tile('plate',128,(x,y)=>y<6||y>121||x<6||x>121?0x424b4d:y>34&&y<89&&x>17&&x<111?0xb9b8ac:0x737e7f)
const textures={particle:'sortie:block/case'}
for(let key of [...Object.keys(paints),'screen','stripe','input','louvre','window','plate'])textures[key]='sortie:block/'+key
let elements=[]
function part(from,to,material,detail={},tilt){
  let faces={}
  for(let dir of ['north','south','west','east','up','down'])faces[dir]={uv:[0,0,16,16],texture:'#'+(detail[dir]||material)}
  elements.push({from,to,faces,...(tilt?{rotation:{origin:[8,13,10],axis:'x',angle:tilt}}:{})})
}
const display={
 gui:{rotation:[18,151,0],translation:[0,-2.23,0],scale:[.57,.57,.57]},
 ground:{translation:[0,2,0],scale:[.30,.30,.30]},
 fixed:{rotation:[0,180,0],translation:[0,-1.5,0],scale:[.55,.55,.55]},
 firstperson_righthand:{rotation:[0,140,0],translation:[0,1,0],scale:[.37,.37,.37]},
 thirdperson_righthand:{rotation:[70,35,0],translation:[0,2,1],scale:[.31,.31,.31]}
}
// Floor console. Stepped casing, recessed door, lipped desktop, keyboard,
// selector dial and hooded monitor. Details have their own supporting faces.
part([1.5,0,2.2],[14.5,.85,13.8],'boot')
part([2.1,.85,2.65],[13.9,1.65,13.35],'iron')
part([2.55,1.65,3.4],[13.45,10.2,13.1],'dark',{south:'louvre'})
for(const x of [2.1,12.5]){
  part([x,1.65,2.4],[x+1.4,10.2,3.4],'rim')
  part([x,1.65,3.4],[x+.45,10.2,13.15],'iron')
}
part([3.55,1.8,2.8],[12.45,9.6,3.4],'case')
part([3.8,2,2.6],[12.2,9.4,2.8],'iron')
part([4.35,2.6,2.51],[11.65,5.7,2.6],'dark',{north:'louvre'})
part([5.1,7.8,2.41],[10.9,8.27,2.6],'black')
part([5.2,8.27,2.25],[10.8,8.69,2.6],'nickel')
part([1.2,10.2,1.2],[14.8,11,13.5],'iron')
part([0,11,.13],[16,11.86,14.5],'black')
part([0,11.86,.13],[16,12.23,14.5],'rim')
part([.4,12.23,.56],[15.6,12.42,14.1],'case')
part([1,12.42,1.24],[10.92,12.76,6.85],'black',{up:'input'})
part([11.5,12.42,1.26],[15.04,12.58,6.9],'dark')
part([12.19,12.58,2.04],[14.25,12.93,4.13],'rim')
part([12.43,12.93,2.28],[14.01,13.28,3.89],'black')
for(let i=0;i<2;i++)part([12+i*1.35,12.58,5],[13.1+i*1.35,12.93,6.25],i?'amber':'ice')
part([4.6,12.42,9.8],[11.4,12.84,13.7],'boot')
part([6,12.84,10.7],[10,16.67,13.17],'iron')
part([1.7,14.1,9.92],[14.3,22.2,11],'iron',{south:'louvre'},22.5)
part([-.24,13.4,7.85],[16.24,22.85,9.92],'dark',{},22.5)
part([.2,13.95,7.54],[15.8,22.48,7.85],'black',{north:'screen'},22.5)
for(const x of [-.86,16.24])part([x,13.25,7.22],[x+.62,23.1,10.11],'rim',{},22.5)
part([-.24,22.85,6.4],[16.24,23.28,10.08],'iron',{},22.5)
part([.06,13.55,7.63],[2.2,13.78,7.85],'ice',{},22.5)
part([13.75,13.55,7.63],[15.7,13.78,7.85],'olive',{},22.5)
json('models/block/control_center',{textures,display,elements})
json('blockstates/control_center',{variants:Object.fromEntries(['north','east','south','west'].map((d,i)=>['facing='+d,{model:'sortie:block/control_center',y:i*90}]))})
elements=[]
// Flat continuous low-iron glazing. Structural ribs, rather than tile borders, frame a run.
// Low-iron laminated safety glazing on the side and translucent channel
// glass above. All fields are periodic across seams. Only the skylight
// carries the long ribs of the extrusion. The sky reflection comes from PBR.
const tau=2*Math.PI
function film(x,y){
  const u=tau*x/512,v=tau*y/512
  return 2.6*Math.sin(u+Math.sin(v))+.9*Math.sin(2*v-u)+.38*Math.cos(7*u+v)
}
for(const sky of [false,true]){
  const name=sky?'skylight':'hangar_glass'
  const flute=x=>sky?(x%32)/32:0
  const ridge=x=>sky?Math.exp(-Math.pow((flute(x)-.5)/.067,2)):0
  const line=(x,y)=>sky?0:(y%128<2?1:0)
  tile(name,512,(x,y)=>tint(sky?0x839497:0x526a70,
    film(x,y)+14*ridge(x)+12*line(x,y)+.9*Math.sin(tau*flute(x))),
    false,(x,y)=>Math.round((sky?171:146)+1.3*film(x,y)+35*ridge(x)+37*line(x,y)))
  tile(name+'_n',512,(x,y)=>{
    const tilt=sky?17*Math.sin(tau*flute(x))*Math.sqrt(ridge(x)):0
    return (128+Math.round(tilt+film(x,y)*.55))*65536+(128+Math.round(film(y,x)*.45))*256+255
  })
  tile(name+'_s',512,(x,y)=>(Math.round((sky?204:234)-16*ridge(x)-37*line(x,y)+film(x,y))<<16)+0x0c00,false,0)
}
json('blockstates/hangar_glass',{variants:{"":{model:'sortie:block/hangar_glass'}}})
json('models/block/hangar_glass',{parent:'minecraft:block/cube_all',render_type:'minecraft:translucent',textures:{all:'sortie:block/hangar_glass'}})
json('models/item/hangar_glass',{parent:'sortie:block/hangar_glass'})
// Epoxy over shot-blasted concrete. The three maps use the same grain and joint mask.
function grain(x,y){
  let h=(Math.imul(x,0x458a31)^Math.imul(y,0x3f0cb7))
  h=Math.imul(h^(h>>>12),0xf5eea3)
  return (h^(h>>>17))&255
}
function seam(x,y){return x===0||y===0}
textures.apron='sortie:block/apron'
tile('apron',512,(x,y)=>{
  const edge=Math.min(x,y,511-x,511-y)
  // Resin trowel courses, bevelled expansion joint and a very fine aggregate.
  const brush=Math.sin((x+Math.sin(y/72)*7)*tau/32)
  return tint(0x858e90,edge<2?-28:edge===2?7:brush+film(x,y)+(grain(x,y)-128)/60)
})
tile('apron_s',512,(x,y)=>Math.min(x,y,511-x,511-y)<2?0x641100:Math.round(206+film(y,x)+grain(x>>1,y>>1)%7)*65536+0x1200,false,0)
tile('apron_n',512,(x,y)=>{
  const edge=i=>i===2?-37:i===509?37:0
  return 0x8080ff+(edge(x)+grain(x,y)%3-1)*65536+(edge(y)+grain(y,x)%3-1)*256
})
json('blockstates/apron',{variants:{"":{model:'sortie:block/apron'}}})
json('models/block/apron',{parent:'minecraft:block/cube_all',textures:{all:'sortie:block/apron'}})
json('models/item/apron',{parent:'sortie:block/apron'})
// Powder-coated steel, galvanized hangar cladding, under-slung lighting.
for(let [name,colour,polish] of [['flange',0x505b5c,184],['chord',0x778283,173],['liner',0xb1b8b6,152],['diffuser',0xe5e8df,211]]){
  textures[name]='sortie:block/'+name
  const n=name==='liner'?512:256
  const pressed=x=>name==='liner'?Math.min(x%128,128-x%128):99
  tile(name,n,(x,y)=>{
    const a=pressed(x)
    const edge=a<3?-22:a<7?-14:a<12?6:0
    const brushed=2*Math.cos(tau*x/n)+(grain(x>>1,y)-128)/97
    return tint(colour,name==='diffuser'?((x%8)<3?-8:0):edge+brushed+film(x,y))
  })
  tile(name+'_s',n,(x,y)=>(polish+Math.round(film(x,y))-(pressed(x)<6?28:0))*65536+(name==='flange'||name==='chord'?230:14)*256,false,name==='diffuser'?218:0)
  tile(name+'_n',n,x=>pressed(x)<10?(x%128<64?0x5e80ff:0xa280ff):0x8080ff)
}
function assembly(id,rotate){
  json('models/block/'+id,{textures:{...textures,particle:'sortie:block/flange'},elements})
  json('blockstates/'+id,{variants:rotate?Object.fromEntries(['north','east','south','west'].map((d,i)=>['facing='+d,{model:'sortie:block/'+id,y:i*90}])):{'':{model:'sortie:block/'+id}}})
  json('models/item/'+id,{parent:'sortie:block/'+id})
  elements=[]
}
elements=[]
part([0,0,0],[16,16,16],'liner')
assembly('cladding',false)
part([1,0,2],[15,16,4],'flange')
part([1,0,12],[15,16,14],'flange')
part([7,0,4],[9,16,12],'chord')
assembly('column',false)
part([0,0,5],[16,1.5,11],'flange')
part([0,14.5,5],[16,16,11],'flange')
part([0,1.5,7],[1.3,14.5,9],'chord')
for(const angle of [-45,45]){
  const z=angle>0?8.1:6.8
  part([7.35,-1.25,z],[8.65,17.25,z+1.1],'chord')
  elements.at(-1).rotation={origin:[8,8,8],axis:'z',angle}
}
assembly('truss',true)
part([0,14.4,5],[16,16,11],'flange')
part([0,12.8,5.3],[16,14.4,10.7],'diffuser')
for(let face of Object.values(elements.at(-1).faces))face.neoforge_data={block_light:15,sky_light:15}
assembly('strip_light',true)
// Inventory studies use dedicated silhouettes. Thin products are shown as
// nested or bundled pieces so a slot remains readable even at 16 px.
const tilt=(axis,angle,origin)=>{elements.at(-1).rotation={axis,angle,origin}}
function icon(id,rot,scale,dy=0){
  const gui={rotation:rot,translation:[0,dy,0],scale:[scale,scale,scale]}
  json('models/item/'+id,{textures,elements,display:{...display,gui}})
  elements=[]
}
// Hangar kit: gable roof, clerestory, two door leaves, tiny parked aircraft.
part([-.4,0,0],[16.4,1.05,16],'dark',{up:'stone'})
part([7.77,1.05,0],[8.23,1.14,6],'cream')
part([1,1.05,14],[15,8.9,15],'case')
for(let x of [1,14]){
  part([x,1.05,3],[x+1,5.12,14],'rim')
  part([x,5.12,3],[x+1,7.39,14],'blueglass')
  part([x,7.39,3],[x+1,9,14],'nickel')
  for(let z of [3,6.55,10.1,13.7])part([x-.13,1.08,z],[x+1.13,8.9,z+.24],'dark')
}
part([1,8,2.55],[15,9.05,3.1],'case')
for(let x of [1,12.6])part([x,1.05,2.7],[x+2.4,8,3],'iron',{north:'louvre'})
for(let k=0;k<6;k++)part([1+k,9+k*.39,2.87],[15-k,9.39+k*.39,14.97],'iron')
for(const dir of [-1,1]){
  const x=dir<0?-.45:8
  for(let [z1,z2,mat] of [[2.11,2.55,'case'],[2.55,6,'nickel'],[6,7.22,'blueglass'],[7.22,10.87,'nickel'],[10.87,12.09,'blueglass'],[12.09,15.54,'nickel']]){
    part([x,11.6,z1],[x+8.45,12.25,z2],mat)
    tilt('z',-22.5*dir,[8,11.9,8])
  }
}
part([7.71,12.17,2.07],[8.29,12.48,15.6],'edge')
part([7.36,2.33,.53],[8.64,3.5,9],'edge')
part([7.64,3.5,2.1],[8.36,4.16,4.1],'blueglass')
for(const sign of [-1,1]){
  part([sign<0?3.13:8.64,2.57,3.2],[sign<0?7.36:12.87,3.05,4.72],'nickel')
  tilt('y',-22.5*sign,[8,2.8,3.2])
  part([7.8+sign*1.32,1.05,4.54],[8.2+sign*1.32,2.77,5.07],'black')
}
part([7.8,1.05,1.72],[8.2,2.33,2.24],'black')
icon('hangar_kit',[21,153,0],.745,.55)
// Flat concrete pavers, edge rebates and a flush guide stripe.
for(let y of [1.7,5.05,8.4]){
  part([.8,y,.8],[15.2,y+.5,15.2],'dark')
  part([.35,y+.5,.35],[15.65,y+3.18,15.65],'stone',{up:'apron'})
  part([.65,y+3.18,.65],[15.35,y+3.35,15.35],'rim')
}
for(let x of [5.35,10.2])part([x,11.75,.7],[x+.62,11.88,15.3],'cream')
icon('apron',[30,143,0],.705,.25)
// Low-iron glazing stacked on a transport rack.
for(let x of [2.2,11.9])part([x,.5,2],[x+1.9,1.8,13.9],'iron')
for(let i=0;i<3;i++){
  let z=4.45+i*2.32,y=11.48+i*1.98,x=2.55-i*.93
  part([x,1.8,z],[x+12.5,y,z+.68],'blueglass',{up:'edge',north:'window',south:'window'})
  part([x-.17,1.8,z-.18],[x+.2,y+.04,z+.72],'ice')
  part([x+12.3,1.8,z-.18],[x+12.7,y+.04,z+.72],'rim')
  part([x+.2,y,z-.08],[x+12.3,y+.24,z+.75],'edge')
}
icon('hangar_glass',[22,145,0],.821)
// A bundle of formed sheets, showing the folds rather than a mapped cube.
for(let n=0;n<3;n++){
  let z=4.55+2.1*n,x=2.1-n*.83,y=12.92+n*1.36
  part([x,.5,z],[x+13.1,y,z+.55],'rim',{north:'nickel'})
  for(let i=0;i<4;i++){
    let a=x+.55+i*3.45
    part([a,.5,z-.9],[a+1.43,y,z],'iron',{north:'edge',up:'white'})
  }
}
icon('cladding',[24,147,0],.836)
part([1,0,1.7],[15,1.1,14.3],'chord')
part([2,1.1,2.6],[14,16.25,4.55],'iron',{up:'edge',north:'chord'})
part([2,1.1,11.45],[14,16.25,13.4],'iron',{up:'edge',south:'rim'})
part([6.95,1.1,4.55],[9.05,16.25,11.45],'case',{up:'edge',east:'iron'})
for(const x of [2.3,12.6])part([x,1.1,4.55],[x+1.1,2.82,11.45],'rim')
icon('column',[37,124,0],.686,-.2)
for(const y of [1.9,11.98]){
  part([-.9,y,4.6],[16.9,y+.55,11.4],'nickel')
  part([-.9,y+.55,5.27],[16.9,y+1.68,10.73],'case',{north:'chord'})
}
for(const x of [-.9,7.4,15.7])part([x,3.58,5.64],[x+1.2,11.98,10.36],'iron')
for(const x of [3.8,12.2])for(const z of [5.8,9.1]){
  part([x-.61,2.23,z],[x+.61,13.33,z+1.1],'rim')
  tilt('z',x>8?45:-45,[x,7.78,8])
}
icon('truss',[22,150,0],.793)
// Seen from below the suspended double-batten luminaire.
for(const x of [1,13.6]){
  part([x,8,5],[x+1.4,12.2,6.1],'iron')
  part([x,8,9.9],[x+1.4,12.2,11],'iron')
  part([x,12.2,4.88],[x+1.4,13.07,11.12],'rim')
}
part([0,7.15,3],[16,9.6,13],'iron',{north:'nickel',up:'rim'})
for(let z of [3.05,11.9])part([0,4.72,z],[16,7.15,z+1.05],'case',{down:'nickel',north:'rim'})
for(let z of [4.38,8.47])part([.34,4.45,z],[15.66,7.15,z+3.15],'white',{down:'diffuser',north:'edge',south:'edge'})
for(let x of [-.65,15.7])part([x,4.25,2.83],[x+.95,9.86,13.17],'case')
icon('strip_light',[-27,145,-12],.75,.4)
part([1,2,2],[15,13.5,14],'olive',{north:'plate'})
part([.7,13.5,1.7],[15.3,14.5,14.3],'iron')
for(let x of [1.86,12.8]){
  part([x,.83,1.7],[x+1.35,2,14.3],'boot')
  part([x,2,1.46],[x+1.35,13.5,2],'dark')
  part([x,14.5,1.46],[x+1.35,14.87,14.44],'dark')
  part([x-.21,9.13,1.11],[x+1.56,11.48,1.46],'rim')
}
icon('vehicle_case',[23,148,0],.73)
// True 22.5 degree roof. Each model meets the next one at the same world
// coordinate, including across the skylights. A vertical return seals each gable.
const pitch=Math.SQRT2-1
tile('roof',512,(x,y)=>tint(0x798485,film(x,y)+(x<7||x>504?-11:x===8||x===503?10:0)+1.7*Math.sin(x*tau/64)))
tile('roof_n',512,x=>x<9?0x5880ff:x>502?0xa880ff:0x8080ff)
tile('roof_s',512,(x,y)=>0x980e00+Math.round(film(y,x))*65536,false,0)
const sheetTextures={roof:'sortie:block/roof',liner:'sortie:block/liner',chord:'sortie:block/chord',
  flange:'sortie:block/flange',pane:'sortie:block/skylight',particle:'sortie:block/chord'}
mkdirSync(new URL('models/block/roof/',base),{recursive:true})
for(let glass of [false,true]){
  const id=glass?'hangar_glass':'cladding'
  const variants={'profile=0':{model:'sortie:block/'+id}}
  for(let n=1;n<=36;n++){
    elements=[]
    let a=(n-1)%18,closed=n>18
    const high=16.28-Math.max(0,a-1)*pitch
    const y=16*(high-Math.floor(high-.63))
    const length=a===0?16:16/Math.cos(Math.PI/8)
    const bottom=y-(a===0?0:pitch*16)
    const incline=()=>{if(a)tilt('z',-22.5,[0,y,0])}
    const layer=glass?'pane':'roof'
    part([0,y-2.64,0],[length,y,16],layer,{down:glass?layer:'liner',east:'chord',west:'chord'})
    incline()
    // Panels abut across the ridge. Omit coincident internal end faces.
    const skin=elements.at(-1).faces
    if(a!==17)delete skin.east
    if(a>1)delete skin.west
    delete skin.south
    delete skin.north
    for(const z of [.04]){
      part([0,y-.41,z],[length,y+.44,z+.97],'chord')
      incline()
    }
    if(closed){
      // Gable cap, cover boards and the fascia behind the gutter.
      if(bottom>2.1)part([0,0,.05],[16,bottom-1.52,15.95],'liner')
      for(const z of [-.85,14.07]){
        // Continue the fascia across course changes without a stepped end
        // silhouette. The legs meet adjacent panels at their common pitch.
        part([0,y-(a>0?8.98:4.8),z],[length,y+.19,z+2.78],'chord')
        incline()
        part([0,y-2.7,z-.07],[length,y+.43,z+2.85],'flange')
        incline()
      }
      if(a===17){
        part([15.02,bottom-4.2,0],[17.35,bottom-.47,16],'flange')
        part([16.91,bottom-.47,0],[17.43,bottom+.53,16],'chord')
      }
    }else if(!glass){
      // Suspended purlins run the full depth of the bay. These bear on
      // each truss and form the mounting rail for the strip lights.
      part([7,0,6.82],[9,y-(a?4.25:1.75),9.18],'flange')
      part([6,0,0],[10,1.5,16],'chord')
    }
    const model='roof/'+id+'_'+n
    json('models/block/'+model,{textures:sheetTextures,ambientocclusion:false,...(glass?{render_type:'minecraft:translucent'}:{}),elements})
    for(const [index,face] of ['east','south','west','north'].entries())
      variants['facing='+face+',profile='+n]={model:'sortie:block/'+model,y:index*90}
  }
  json('blockstates/'+id,{variants})
}
// External door gear. A recessed pocket, paired rollers, a lintel with an
// undercut and low-contrast safety markings on the two lower posts only.
const portalVariants={}
for(const [id,glyph] of [['bay_zero',0],['bay_one',1]]){
  textures[id]='sortie:block/'+id
  tile(id,512,(x,y)=>{
    const dx=Math.abs(x-256),dy=Math.abs(y-251)
    const edge=Math.sqrt(Math.max(0,dx-79)**2+Math.max(0,dy-122)**2)
    const zero=edge<78&&(dx>95||dy>138||edge>21)
    const one=(x>246&&x<310&&y>52&&y<449)||(y>52&&y<187&&x>162&&x<271&&x+y>308&&x+y<386)
    if(glyph?one:zero)return 0xdddcd0
    if(y>482&&y<500)return 0xb89b61
    return tint(0x323d41,2*Math.cos(y*tau/512))
  })
  tile(id+'_s',512,()=>0x9a0b00,false,0)
  tile(id+'_n',512,()=>0x8080ff)
}
for(let kind=0;kind<8;kind++){
  elements=[]
  if(kind<=1){
    part([.5,0,8],[15.5,16,16],'flange')
    part([2,0,4],[14,16,8],'chord')
    for(const x of [.5,13.5])part([x,0,2],[x+2,16,8],'nickel')
    part([3,0,3],[13,16,4],'dark')
    if(kind===1){
      part([1.5,0,1],[14.5,16,2.99],'boot',{north:'stripe'})
      part([1,0,.48],[15,1.35,1],'iron')
    }else{
      part([5.8,0,2],[10.2,16,3],'black')
      part([7.18,0,1.4],[8.82,16,2],'chord')
    }
  }else if(kind===2||kind===3){
    part([0,2.5,8],[16,15.5,16],'flange')
    part([0,4,2],[16,14,8],'dark')
    part([0,13.98,.8],[16,15.7,7.97],'chord')
    part([0,7,1.5],[16,13.9,2],'iron')
    part([0,3,.8],[16,4.5,7.9],'chord')
    part([0,1.3,12],[16,2.5,14],'black')
    if(kind===3){
      part([.6,1.2,3],[15.4,3,9.6],'case')
      part([1.3,.38,3.6],[14.7,1.2,9.1],'diffuser')
    }
  }else if(kind<6){
    part([-8,-1,11],[8,17,15.98],'chord')
    part([-8,-.5,10.45],[8,16.5,11],'dark',{north:kind===4?'bay_zero':'bay_one'})
  }else if(kind===6){
    part([0,0,3.1],[16,16,16],'flange')
    for(let y=1;y<16;y+=2.7)part([.1,y,1.1],[15.9,y+.61,3.1],'chord')
    part([0,0,1],[.8,16,3.2],'flange')
  }else{
    part([0,0,2.3],[16,16,16],'liner')
    for(const x of [0,14.98])part([x,0,1],[x+1.02,16,2.3],'chord')
    part([1.02,.12,2.1],[14.98,.51,2.3],'iron')
  }
  json('models/block/portal_'+kind,{textures:{...textures,particle:'sortie:block/flange'},elements})
  for(const [index,face] of ['north','east','south','west'].entries())
    portalVariants['facing='+face+',part='+kind]={model:'sortie:block/portal_'+kind,y:index*90}
}
json('blockstates/portal',{variants:portalVariants})
json('models/item/portal',{parent:'sortie:block/portal_0',display:{gui:{rotation:[27,146,0],translation:[0,0,0],scale:[.7,.7,.7]}}})
