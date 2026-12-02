const CACHE="english-omega-pwa-v16";
const FILES=["./","./index.html","./manifest.webmanifest","./icons/icon.svg","./emma-assets/emma-original-head-front.png","./emma-3d.js","./vendor/three.min.js","./vendor/gltf-loader.js","./emma-assets/emma-base-rigged.glb"];
self.addEventListener("install",event=>event.waitUntil(caches.open(CACHE).then(cache=>cache.addAll(FILES)).then(()=>self.skipWaiting())));
self.addEventListener("activate",event=>event.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(key=>key.startsWith("english-omega-pwa-")&&key!==CACHE).map(key=>caches.delete(key)))).then(()=>self.clients.claim())));
self.addEventListener("fetch",event=>{
  if(event.request.method!=="GET")return;
  const url=new URL(event.request.url);
  if(url.origin!==self.location.origin)return;
  event.respondWith(caches.match(event.request).then(cached=>{
    const network=fetch(event.request).then(response=>{
      if(response&&response.ok){const copy=response.clone();caches.open(CACHE).then(cache=>cache.put(event.request,copy));}
      return response;
    });
    return cached||network.catch(()=>caches.match("./index.html"));
  }));
});