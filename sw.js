const CACHE="joo-music-v3";
const ASSETS=["./","./index.html","./manifest.json","./icon.svg"];
self.addEventListener("install",e=>e.waitUntil(caches.open(CACHE).then(c=>c.addAll(ASSETS)).then(()=>self.skipWaiting())));
self.addEventListener("activate",e=>e.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(k=>k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim())));
self.addEventListener("fetch",e=>{
  if(e.request.method!=="GET"||new URL(e.request.url).origin!==location.origin)return;
  e.respondWith(fetch(e.request).then(response=>{
    if(response.ok)caches.open(CACHE).then(cache=>cache.put(e.request,response.clone()));
    return response;
  }).catch(()=>caches.match(e.request).then(cached=>{
    if(cached)return cached;
    throw new Error("The requested resource is unavailable while offline.");
  })));
});
