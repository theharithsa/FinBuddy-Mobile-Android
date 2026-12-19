const cats=[['Dining','Food & Dining','peach','Food'],['Shopping','Shopping','mint','Shopping'],['Transport','Transportation','blue','Travel'],['Wifi','Bills & Utilities','purple','Bills']]
let typeIndex=0, filter=-1, filterDraft=-1, q='', selectedMethod='Cash'
const receipt=()=>`<div class="paper"><div class="center"><b style="font-size:19px">FRESH GROCER</b><br>Bengaluru · Store 08<br>13 Dec 2026 &nbsp; 09:27</div><hr><div class="between">Vegetables <span>₹480.00</span></div><div class="between">Basmati rice <span>₹620.00</span></div><div class="between">Milk & curd <span>₹180.00</span></div><hr><div class="between">Subtotal <span>₹1,280.00</span></div><div class="between">Offer <span>−₹30.00</span></div><hr><div class="between"><b>TOTAL</b><b>₹1,250.00</b></div><div class="barcode"></div></div>`
const catButtons=(id,action)=>`<div class="catgrid">${cats.map(([ic,label,t,short],i)=>`<button class="${i===id?'picked':''}" aria-pressed="${i===id}" data-go="${action}:${i}"><span class="tile ${t}">${icon(ic,23)}</span>${short}</button>`).join('')}</div>`
function ledgerList(){
 let list=records.filter(r=>(filter<0||r[2]===cats[filter][1])&&r.slice(1,3).join(' ').toLowerCase().includes(q.toLowerCase()))
 let days=[...new Set(list.map(r=>r[4]))]
 return `<div class="between" style="margin:18px 0 8px"><span class="muted">${list.length} ${list.length===1?'expense':'expenses'}</span><b style="font-size:24px;letter-spacing:-.8px">${money(spent(list))}</b></div>`+(days.length?days.map(day=>`<div class="day">${day===13?'Today · ':''}${day} December</div>`+group(list.filter(r=>r[4]===day).map(r=>expenseRow(r,records.indexOf(r))).join(''))).join(''):'<div class="empty"><h2>No expenses found</h2><p class="muted">Try a different category or search term.</p>'+btn('Clear filters','clear')+'</div>')
}
function expenses(k){
 const r=records[edited]||records[0]||['Dining','Chai and breakfast','Food & Dining',240,9,'peach']
 const b=bills[selectedBill]||bills[0]
 const paidList=bills.filter((_,i)=>paidIds.has(i))
 const paymentFor=item=>records.find(r=>r[7]===bills.indexOf(item))
 const paidAmount=750+paidList.reduce((s,item)=>s+paymentFor(item)[3],0)
 const paidRow=item=>{
  const expense=paymentFor(item)
  return row(item[0],item[1],expense[4]+' Dec · '+(item[1]===expense[1]?'Recorded':'Linked'),'entry:'+records.indexOf(expense),money(expense[3]),item[5])
 }
 const open=bills.filter((_,i)=>!paidIds.has(i))
 const billMenu=(item,action='')=>row(item[0],item[1],item[4]+' Dec · '+item[2],action,money(item[3]),item[5])
 switch(k){
 case 'expenses':
 return page('Expenses',`<div class="line"><label class="search">${icon('Search',22)}<input type="search" aria-label="Search expenses" id="query" placeholder="Search expenses"></label>${topBtn('SlidersHorizontal','filters','Filters')}</div><div class="chips" style="margin-top:14px">${chip('December '+icon('ChevronDown',16),'filters',true)+chip(filter<0?'Category '+icon('ChevronDown',16):cats[filter][3]+' ×',filter<0?'filters':'clear',filter>=0)+chip('Person','filters')}</div><div id="results">${ledgerList()}</div>`,'',topBtn('ChartNoAxesCombined','overview','Spending overview'))
 case 'filters':
 return sheet('Filter expenses',stack('<b>When</b><div class="chips">'+chip('This month','preset',true)+chip('Last month','november')+chip('Custom dates','toast:Choose a date range')+'</div><b>Category</b>'+catButtons(filterDraft,'filter')+field('Person','Everyone','Users')+field('Sort by','Most recent first','Clock')+btn('Show expenses','applyFilter')+btn('Clear filters','clear','','secondary')))
 case 'add':
 return sheet('Add expense',stack(`<button class="scan" data-go="scan"><span class="tile">${icon('ScanReceipt',27)}</span><span class="grow"><b>Scan a bill</b><small>Photo or PDF · Up to 5 MB</small></span>${icon('ChevronRight')}</button>
 <div class="between"><div class="amountline" id="amount">${money(+amount||0)}</div>${chip(icon('CalendarDays',17)+'Today','details')}</div>${catButtons(typeIndex,'cat')}
 <div class="between"><button class="link" data-go="details">${icon('Plus',18)} Add note & details</button><button class="link" data-go="templates">${icon('Repeat2',18)} Templates</button></div>
 <div class="pad">${'123456789.0x'.split('').map(c=>`<button data-go="digit:${c}" aria-label="${c==='x'?'Backspace':c}">${c==='x'?'⌫':c}</button>`).join('')}</div>
 ${btn('Save expense','saveExpense','Check')}`))
 case 'scan':
 return `<div class="camera"><header>${topBtn('X','back','Cancel')}<b>Scan a bill</b>${topBtn('Zap','toast:Flash preview','Flash')}</header><div class="center"><h2>Fit the bill in the frame</h2><p class="small">Sample receipt · No camera access</p></div><div class="capture">${receipt()}<i class="beam"></i></div><div class="between capturebar">${topBtn('FileText','review','Choose a file')}<button aria-label="Capture receipt" class="shutter" data-go="review"></button>${topBtn('CircleHelp','uncertain','Check scan')}</div></div>`
 case 'review':case 'uncertain':case 'templateExpense':{
  const temp=k==='templateExpense', unsure=k==='uncertain'
  const prompt=unsure?'Keep the amount you typed or use the total after the discount.':temp?'Weekly · Check before saving':'Total after ₹30 discount'
  return sheet(temp?'Use template':'Review expense',stack(
    `<div class="between"><div class="amountline">${money(temp?240:unsure?1280:1250)}</div><span class="tag ${unsure?'peach':'mint'}">${icon(temp?'Repeat2':unsure?'AlertCircle':'Check',16)}${temp?'Recurring':unsure?'Check total':'Scanned'}</span></div>
    <div class="muted">${prompt}</div>
    ${unsure?btn('Use scanned total · ₹1,250','review','','secondary'):''}
    ${field('Note',temp?'Chai and breakfast':'Fresh Grocer','Pencil')+field('Category','Food & Dining','Dining')}
    <div class="line">${field('Date','13 Dec 2026','CalendarDays')+field('Paid with',temp?'Cash':'Google Pay','Wallet')}</div>
    ${temp?'':row('Paperclip','Receipt attached','Photo · 324 KB','receipt','','blue')}
    ${btn('Save expense','saveExpense','Check')+btn(temp?'Change details':'Scan again',temp?'details':'scan','','secondary')}`))
 }
 case 'details':return sheet('Expense details',stack(field('Note','Add a description','Pencil')+field('Date','Today, 13 Dec','CalendarDays')+field('App or payment method',selectedMethod,'CreditCard')+'<div class="chips">'+chip('Cash','method:Cash',selectedMethod==='Cash')+chip('Google Pay','method:Google Pay',selectedMethod==='Google Pay')+chip('+ App','addMethod')+'</div>'+field('For','Choose people','Users')+row('Paperclip','Attach a receipt','Image or PDF','scan')+btn('Done','back')))
 case 'addMethod':return sheet('Add a payment app',stack(field('App name','PhonePe','Wallet')+note('You can choose this app for future expenses.')+btn('Add PhonePe','method:PhonePe')))
 case 'receipt':return page('Receipt',stack('<div class="receiptfield">'+receipt()+'</div>'+btn('Back to expense','back','','secondary')))
 case 'entry':return page('Expense details',stack(card(stack(`<div class="line">${icon(r[0])}${r[2]}</div><div class="amount">${money(r[3])}</div><h2>${r[1]}</h2>`),r[5])+pair('Date',r[4]+' Dec 2026')+pair('Payment method',r[6]||'Cash')+pair('Added by','Asha Rao')+(r[1]==='Fresh Grocer'?row('Paperclip','View receipt','Photo · 324 KB','receipt'):'')+(r[7]!==undefined||r[1]==='Broadband'?note('This expense is linked to a bill payment.'):btn('Remove expense','deleteExpense','Trash2','outlined'))),'expenses',topBtn('Pencil','editExpense','Edit expense'))
 case 'editExpense':return page('Edit expense',stack(field('Amount',money(r[3]),'Rupee')+field('Category',r[2],r[0])+field('Description',r[1],'Pencil')+field('Date',r[4]+' Dec 2026','CalendarDays')+field('Paid with',r[6]||'Cash','Wallet')+btn('Save changes','back')))
 case 'deleteExpense':return sheet('Remove this expense?',stack(row(r[0],r[1],r[4]+' Dec','',money(r[3]),r[5])+btn('Remove expense','removeExpense','Trash2','danger')+btn('Cancel','back','','secondary')))
 case 'bills':case 'paidBills':case 'schedules':{
  const id=['bills','paidBills','schedules'].indexOf(k)
  const summary=`<div class="between"><b>${id?'Paid this month':'Still due in December'}</b>${icon(id?'Check':'CalendarDays',24)}</div><div class="amount" style="margin-top:9px">${money(id?paidAmount:due())}</div>`
  return page('Bills & EMIs',tabs([['Upcoming','bills'],['Paid','paidBills'],['Schedules','schedules']],id)+'<div style="height:18px"></div>'+(id!==2?card(summary,id?'mint':'purple'):'')+
   (id===0?section('Coming up')+group(open.map(item=>billMenu(item,'bill:'+bills.indexOf(item))).join('')||card('All paid for December','mint'))+note('Record payments you’ve already made. FinBuddy won’t move money.','CircleHelp'):
   id===1?section('Payments')+group(paidList.map(paidRow).join('')+row('Wifi','Broadband','5 Dec · Recorded','entry:'+records.findIndex(r=>r[1]==='Broadband'),money(750),'purple'))+note('Each payment links to one expense.'):
   group(bills.map((item,i)=>billMenu(item,'editBill:'+i)).join('')+row('Wifi','Broadband','Monthly · 5th','toast:Broadband schedule',money(750),'purple')))+
   '<div style="height:14px"></div>'+btn('Add bill','newBill','Plus','secondary'),'home',topBtn('Plus','newBill','Add bill'))
 }
 case 'bill':
 return sheet('Record payment',stack(card(stack(`<div class="line">${icon(b[0],25)}<h2>${b[1]}</h2></div><div class="amount">${money(b[3])}</div><span>Due ${b[4]} Dec · ${b[2]}</span>`),b[5])+field('Paid on','Today, 13 Dec','CalendarDays')+field('Category','Bills & Utilities','Zap')+note('This records a payment you’ve made. Your amount left after bills stays at '+money(left())+'.')+btn('Record as a new expense','recordBill','Check')+btn('Link an existing expense','link','ReceiptText','secondary')))
 case 'link':return sheet('Link an expense',stack(note('Choose an unlinked expense for '+b[1]+'. Linked payments appear only once in your ledger.')+group(records.filter(r=>r[7]===undefined&&r[1]!=='Broadband').slice(0,4).map(item=>row(item[0],item[1],item[4]+' Dec','linkItem:'+records.indexOf(item),money(item[3]),item[5])).join(''))+btn('Back to payment','back','','secondary')))
 case 'newBill':case 'editBill':return page(k==='newBill'?'Add bill':'Edit bill',stack(field('Name',k==='newBill'?'Electricity':b[1],'Pencil')+field('Expected amount',k==='newBill'?'₹1,680':money(b[3]),'Rupee')+field('Due date',k==='newBill'?'20 Dec 2026':b[4]+' Dec 2026','CalendarDays')+'<b>Repeat</b>'+tabs([['Once','toast:Once'],['Monthly','toast:Monthly'],['Yearly','toast:Yearly']],1)+btn('Save schedule','schedules')))
 }
}
function handleExpense(t,a,v){
 const done=(to,message)=>{historyStack=[];show(to);notice(message);return true}
 if(t==='add'){amount='';typeIndex=0;selectedMethod='Cash'}
 if(t==='expenses'){filter=-1;q=''}
 if(t==='filters')filterDraft=filter
 if(a==='digit'){
  if(v==='x')amount=amount.slice(0,-1)
  else if(/^\d{0,7}(?:\.\d{0,2})?$/.test(amount+v))amount+=v
  const [whole,decimals]=amount.split('.')
  const display=$('#amount')
  display.textContent=money(+whole||0)+(decimals!==undefined?'.'+decimals:'')
  display.style.fontSize=display.textContent.length>8?'23px':display.textContent.length>6?'30px':''
  return true
 }
 if(a==='method'){selectedMethod=v;if(current==='addMethod')go('back');else show('details',{instant:true});return true}
 if(a==='cat'||a==='filter'||a==='preset'){if(a==='cat')typeIndex=+v;else filterDraft=filterDraft===+v||a==='preset'?-1:+v;show(current,{instant:true});return true}
 if(['applyFilter','clear'].includes(a)){q='';filter=a==='clear'?-1:filterDraft;historyStack=[];show('expenses');return true}
 if(a==='saveExpense'){
 const temp=current==='templateExpense', manual=current==='add'
 if(manual&&!(+amount>0)){notice('Enter an amount above ₹0');return true}
 const [ic,name,tone]=cats[manual?typeIndex:0]
 const value=manual?+amount:temp?240:current==='uncertain'?1280:1250
 records.unshift([ic,manual?name:temp?'Chai and breakfast':'Fresh Grocer',name,value,13,tone,manual?selectedMethod:temp?'Cash':'Google Pay'])
 return done('home',money(value)+' expense saved')
 }
 if(a==='removeExpense'){
 const item=records[edited];if(item&&item[7]===undefined&&item[1]!=='Broadband')records.splice(edited,1)
 return done('expenses','Expense removed')
 }
 if(['entry','bill','editBill'].includes(a)&&v!==undefined){if(a==='entry')edited=+v;else selectedBill=+v;historyStack.push(current);show(a);return true}
 if(a==='recordBill'||a==='linkItem'){
 const b=bills[selectedBill]
 if(paidIds.has(selectedBill)){notice('Already recorded');return true}
 if(a==='recordBill')records.unshift([b[0],b[1],'Bills & Utilities',b[3],13,b[5],'',selectedBill])
 else records[+v][7]=selectedBill
 paidIds.add(selectedBill)
 return done('paidBills',a==='recordBill'?'Payment recorded once':'Existing expense linked')
 }
 return false
}
document.addEventListener('input',e=>{if(e.target.id==='query'){q=e.target.value;$('#results').innerHTML=ledgerList()}})
