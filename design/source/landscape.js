// Original layered Western Ghats landscape. Repaint the sky, water and windows at night.
let sceneNumber=0
function valley(night=dark()){
  const id='land'+(++sceneNumber)
  const c = night ? ['#252248','#363469','#845892','#d899d2','#383775','#383267','#272655','#1e1b43','#171533','#f0deff','#a687cc','#b69dd4'] :
    ['#dfdafa','#ebe5ff','#ffded4','#f8b9b1','#b0a3e6','#9285ce','#7262b5','#554391','#382b68','#fff0a9','#a998df','#ffd6ca']
  function tree(x,y,h,col){
    return '<g fill="'+col+'" transform="translate('+x+' '+y+') scale('+h/100+')"><path d="M0-100L-10-68L-5-70L-17-46L-9-49L-22-26L-12-30L-26-10L-2-12L-2 0H2V-13L26-10L13-31L22-27L10-50L17-47L6-70L10-69Z"/></g>'
  }
  const grove=(x,y,h,n,unit,color)=>Array.from({length:n},(_,i)=>tree(x+i*unit,y+4*Math.cos(i*1.5),h*(0.56+0.45*Math.cos(i*5)**2),c[color])).join('')
  return `<svg class="valley" aria-hidden="true" viewBox="0 0 362 199" preserveAspectRatio="none">
    <defs><linearGradient id="${id}s" x2="0" y2="1"><stop stop-color="${c[0]}"/><stop offset=".4" stop-color="${c[1]}"/><stop offset=".74" stop-color="${c[2]}"/><stop offset="1" stop-color="${c[3]}"/></linearGradient>
    <linearGradient id="${id}w" x2=".13" y2="1"><stop stop-color="${c[11]}"/><stop offset="1" stop-color="${c[10]}"/></linearGradient></defs>
    <path fill="url(#${id}s)" d="M0 0h362v199H0z"/>
    ${night?Array.from({length:37},(_,i)=>'<circle cx="'+(170+(i*113)%193)+'" cy="'+(6+(i*i*13)%80)+'" r="'+(.4+i%3*.28)+'" fill="#fff8eb" opacity=".8"/>').join(''):''}
    <g class="sunrise"><circle cx="273" cy="91" r="49" fill="${c[9]}" opacity=".13"/><circle cx="273" cy="91" r="38" fill="${c[9]}" opacity=".23"/><circle cx="273" cy="91" r="28" fill="${c[9]}"/>${night?'<circle fill="'+c[1]+'" cx="284" cy="81" r="24"/>':''}</g>
    <g fill="#fffdfc" opacity="${night?.13:.65}"><path d="M185 96q1-4 10-4q3-9 15-5q9-15 23-1q11-2 15 5q15 0 20 5zM282 62q5-5 14-4q9-10 23-3q13-16 28-1q9-3 20 8Z"/><path d="M111 129q10-5 22-4q6-10 21-6q9-11 23 0q8-2 16 5q8-1 21 5z"/></g>
    <g class="birds" stroke="${night?'#fce9ff':'#54447c'}" stroke-width="1.6" stroke-linecap="round" fill="none"><path d="M199 55q5-1 9 3q1-5 6-7M224 42q3-1 6 2q1-4 5-5M226 67q4-2 7 1q2-4 6-4"/></g>
    <path fill="${c[4]}" d="M0 142l27-3 29 6 25-6 12 3 47-11 23 5 28-12 10 1 23-13 28 8 22-14 7 1 22-14 26 9 35-14v113H0Z"/>
    <path fill="${c[5]}" d="M0 147q67-17 114 0q17-1 40-9l16 2 31-9 16 2 29-12 10 2 43-14 31-3 34-15v110H0Z"/>
    ${grove(255,134,17,25,5,6)}
    <path fill="${c[6]}" d="M0 137q47 2 95 18l80-4 66-16 32-3 50-20 43 1v90H0Z"/>
    <path fill="url(#${id}w)" d="M0 153h352v47H0Z"/>
    <g stroke="${c[9]}" stroke-width="1.7" stroke-linecap="round" opacity=".7"><path d="M155 160h62m-23 4h74m-83 6h27m1 4h20m-83 9h51m-41 8h19m-66-29h26"/></g>
    <path fill="${c[7]}" d="M372 118q-43 12-89 19l-27 9-78 9 109 5-34 7 112 9Z"/>
    ${grove(3,157,20,14,7,7)}
    <path fill="${c[7]}" d="M-5 139q37-3 69 11l85 10 26 4-67 2 52 10-165 12Z"/>
    <g transform="translate(291 127)"><path fill="#ffc7a3" d="M-17 10V-6L-4-19L9-4V9Z"/><path fill="${c[7]}" d="M8-6h20V9H8z"/><path fill="${c[8]}" d="M-22-5l17-17h21L33-5H7L-5-17-16-5Z"/><path fill="${c[8]}" d="M16-22h4v10h-4zM-11 10V-2h6v12z"/><path fill="#fff2ac" d="M-2-3H4V3H-2ZM12-2H17V4H12ZM20-2h5V4h-5z"/><path stroke="#fff3ed" stroke-width="2" fill="none" stroke-linecap="round" opacity=".65" d="M18-26q-5-3-1-7t-3-7"/></g>
    ${tree(263,146,37,c[7])+tree(251,148,24,c[7])+tree(330,143,47,c[7])+tree(343,148,64,c[7])}
    <path fill="${c[8]}" d="M0 158q42-5 89 17l38 5-16 3 55 16H0ZM362 128q-17 0-29 15l-35 9-17 7 30 6-52 5-18 10-48 19h169Z"/>
    ${tree(2,173,61,c[8])+tree(24,176,39,c[8])+tree(43,175,29,c[8])+grove(51,181,25,5,8,8)+tree(360,158,91,c[8])+tree(341,172,43,c[8])+grove(277,185,35,6,10,8)}
    <path d="M0 182l112 9 57 8H0zm362-15-80 8-56 24h136z" fill="${c[8]}"/>
  </svg>`
}
