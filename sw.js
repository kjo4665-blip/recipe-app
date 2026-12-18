// 최소 서비스 워커: 설치 가능 조건을 맞추기 위한 용도. API 응답은 캐시하지 않는다.
self.addEventListener("install", (e) => self.skipWaiting());
self.addEventListener("activate", (e) => e.waitUntil(self.clients.claim()));
self.addEventListener("fetch", (e) => {
  if (e.request.method !== "GET") return;
  // 화면(HTML)은 항상 서버에서 새로 받는다. 나머지도 네트워크 우선.
  const req = e.request.mode === "navigate" ? new Request(e.request, { cache: "no-store" }) : e.request;
  e.respondWith(fetch(req).catch(() => caches.match(e.request)));
});
