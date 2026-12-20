# ProxyPin 1.4.0 – modifications

1. **HTTPS capture on by default** – `lib/network/bin/configuration.dart`
   (`enableSsl` defaults to true, also when an older config file has no such key; an explicit saved "off" is kept).
2. **Every capture is sent to a local API** – `lib/network/components/local_api_interceptor.dart`
   POSTs one HAR-style JSON per finished request/response to `http://127.0.0.1:5003/`
   (headers `X-ProxyPin-Source: proxypin`, `X-ProxyPin-Phase: complete|error`).
   Host/port/path/enable switch: static fields at the top of that class.
3. **Free-floating main button**
   - inside the app: `lib/ui/component/draggable_floating.dart` (drag anywhere, position remembered, tap works as before)
   - over other apps: `FloatingButtonService.kt` (overlay, draggable, green = running / grey = stopped,
     tap = same start/stop logic as the in-app button)
4. **Stays alive in the background**
   - Flutter engine is kept alive after the screen closes (`MainActivity.kt`) – the proxy server keeps running
   - foreground service + notification (actions: "Hide button", "Exit ProxyPin")
   - asks once for "Display over other apps" and "ignore battery optimisation"
