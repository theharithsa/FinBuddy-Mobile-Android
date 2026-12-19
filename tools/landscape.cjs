// Rasterise the original SVG at XXXHDPI in layers, so Compose can move the sun and birds separately.
const fs=require('node:fs')
const {Resvg}=require('@resvg/resvg-js')
const valley=require('node:vm').runInNewContext(fs.readFileSync('design/source/landscape.js','utf8')+'\nvalley')
for (const theme of ['day','night']) {
 const svg=valley(theme==="night").replace("<svg ",'<svg xmlns="http://www.w3.org/2000/svg" ')
 const start=svg.indexOf('<g class="sunrise"')
 const middle=svg.indexOf('</g>',start)+4
 const birds=svg.indexOf('<g class="birds"')
 const end=svg.indexOf('</g>',birds)+4
 const head=svg.slice(0,svg.indexOf('</defs>')+7)
 const parts={sky:svg.slice(0,start)+'</svg>',sun:head+svg.slice(start,middle)+'</svg>',birds:head+svg.slice(birds,end)+'</svg>',land:head+svg.slice(middle,birds)+svg.slice(end)}
 for(const [name,source] of Object.entries(parts)){
  const renderer=new Resvg(source,{fitTo:{mode:"width",value:1448}})
  fs.writeFileSync('app/src/main/res/drawable-nodpi/'+name+'_'+theme+'.png',renderer.render().asPng())
 }
}
