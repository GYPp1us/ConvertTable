/* Replay the edition offline on a private loopback port. No external requests. */
const {chromium}=require('playwright'),http=require('http'),fs=require('fs'),path=require('path');
const root=path.resolve(process.argv[2]),dest=path.resolve(process.argv[3]);
const server=http.createServer((req,res)=>{
  const part=new URL(req.url,'http://localhost').pathname;
  const f=path.resolve(root,'.'+(part==='/'?'/index.html':part));
  if(!f.startsWith(root+path.sep)||!fs.existsSync(f)||!fs.statSync(f).isFile()){res.writeHead(404);res.end();return}
  res.setHeader('Content-Type',({'.html':'text/html; charset=utf-8','.json':'application/json','.png':'image/png','.webp':'image/webp'})[path.extname(f)]||'application/octet-stream');fs.createReadStream(f).pipe(res);
});
(async()=>{await new Promise(r=>server.listen(0,'127.0.0.1',r));const base='http://127.0.0.1:'+server.address().port+'/';
 const b=await chromium.launch({executablePath:process.env.CHROME,headless:true,args:['--no-sandbox','--disable-background-networking']});
 const answer={contexts:[],engine:b.version()};fs.mkdirSync(dest,{recursive:true});
 try{for(const width of [320,390,1280]){
   const page=await b.newPage({viewport:{width,height:820},reducedMotion:'reduce'});const errors=[];
   await page.route('**/*',r=>r.request().url().startsWith(base)?r.continue():r.abort());
   page.on('pageerror',e=>errors.push(String(e)));await page.goto(base,{waitUntil:'load'});
   let tested=0;const groups=page.locator('#groups button'),choices=page.locator('#choices button');
   for(let i=0;i<await groups.count();i++){
     await groups.nth(i).click();
     for(let j=0;j<await choices.count();j++){
       await choices.nth(j).click();
       for(const [toggle,expected] of [['#one',440],['#two',880]]){
         await page.locator(toggle).click();
         const row=await page.evaluate(async()=>{const im=document.querySelector('#photo');await im.decode();const r=im.getBoundingClientRect();return [im.naturalWidth,im.naturalHeight,Math.ceil(document.documentElement.scrollWidth-innerWidth),r.width,document.querySelector('#original').href===im.src,document.querySelectorAll('#choices [aria-pressed=true]').length,document.querySelectorAll('#groups [aria-pressed=true]').length]});
         if(row[0]!==expected||row[1]!==expected*250/440||row[2]>0||row[3]<=0||!row[4]||row[5]!==1||row[6]!==1)throw Error('capture '+[width,i,j,toggle,row]);
         tested++;
       }
     }
   }
   await page.goto(base+'#guide/book-3/1x');await page.reload();await page.locator('#photo').evaluate(im=>im.decode());if(await page.locator('#title').textContent()!=='守住三圈')throw Error('deep-link reload');
   await page.keyboard.press('ArrowRight');if(await page.locator('#title').textContent()!=='拨动气候')throw Error('keyboard next');
   await page.keyboard.press('ArrowLeft');if(await page.locator('#title').textContent()!=='守住三圈')throw Error('keyboard previous');
   await page.locator('#two').click();await page.getByText('并排看状态与雪场',{exact:true}).click();
   await page.evaluate(async()=>{for(const i of document.images){i.loading='eager';await i.decode()}});
   await page.getByText('并排看状态与雪场',{exact:true}).click();await page.locator('#groups button').first().click();await page.locator('#photo').evaluate(im=>im.decode());
   await page.screenshot({path:path.join(dest,'gallery-'+width+'.png')});
   if(tested!==32||errors.length)throw Error(JSON.stringify({tested,errors}));
   answer.contexts.push({viewport:width,sizes_and_states:tested,broken_images:0,horizontal_overflow:0,keyboard_and_reload:true,reduced_motion:true});await page.close();
 }}finally{await b.close();server.close()}fs.writeFileSync(path.join(dest,'browser.json'),JSON.stringify(answer,null,2)+'\n');console.log(JSON.stringify(answer))
})().catch(e=>{console.error(e);process.exitCode=1;server.close()});
