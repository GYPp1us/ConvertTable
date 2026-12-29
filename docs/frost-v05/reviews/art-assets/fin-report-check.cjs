/* Check exported standalone artwork report at desktop and mobile widths. */
const {chromium}=require('playwright'), fs=require('node:fs'), path=require('node:path'), crypto=require('node:crypto'), {pathToFileURL}=require('node:url'),assert=require('node:assert/strict');
(async()=>{const [site,output]=process.argv.slice(2), pageURL=pathToFileURL(path.resolve(site,'report.html')).href;
const b=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM,args:['--no-sandbox','--disable-dev-shm-usage']});const results=[];
try {for(const width of [320,390,1280]){
 const page=await b.newPage({viewport:{width,height:850}});const errors=[];page.on('pageerror',e=>errors.push(String(e)));await page.goto(pageURL);
 const data=await page.evaluate(async()=>{await Promise.all([...document.images].map(i=>i.decode()));const urls=[...document.querySelectorAll('a[href]')].map(a=>a.getAttribute('href'));return {urls,overflow:document.documentElement.scrollWidth-innerWidth,imgs:[...document.images].map(i=>[i.naturalWidth,i.naturalHeight])}});
 for(const href of data.urls){if(!href.startsWith('data:'))assert.ok(fs.statSync(path.resolve(site,href.split('#')[0])).isFile(),href)}
 const bytes=Buffer.from(data.urls.find(x=>x.startsWith('data:application/zip;base64,')).split(',')[1],'base64'),digest=crypto.createHash('sha256').update(bytes).digest('hex');
 assert.deepEqual(data.imgs,[[276,188],[276,188],[374,140]]);assert.equal(digest,'992a0ec6b26c1e35dc120ca7d65be59aabb75362b38082743aaf814e3b2c7797');assert.equal(data.overflow,0);assert.deepEqual(errors,[]);
 results.push({width,working_links:data.urls.length,cropped_plates:data.imgs,download_bytes:bytes.length,download_sha256:digest,overflow_px:data.overflow,page_errors:errors.length});await page.close();
}}finally{await b.close()}fs.writeFileSync(output,JSON.stringify(results,null,2)+'\n');console.log('offline report and bidirectional gallery links: 3 widths')})().catch(e=>{console.error(e);process.exitCode=1});
