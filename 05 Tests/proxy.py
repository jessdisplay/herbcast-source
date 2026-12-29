import asyncio,os
# a phone-to-TV link that can be cut or frozen: write ok / cut / freeze into /tmp/link
mode=lambda:open('/tmp/link').read().strip() if os.path.exists('/tmp/link') else 'ok'
live=set()
async def pipe(r,w):
    try:
        while True:
            d=await r.read(65536)
            if not d: break
            while mode()=='freeze': await asyncio.sleep(.05)
            w.write(d); await w.drain()
    except Exception: pass
    finally: w.close()
async def conn(r,w):
    if mode()=='cut': w.close(); return
    while mode()=='freeze': await asyncio.sleep(.05)
    r2,w2=await asyncio.open_connection('127.0.0.1',8377); live.update((w,w2)); await asyncio.gather(pipe(r,w2),pipe(r2,w)); live.difference_update((w,w2))
async def watch():
    while True:
        if mode()=='cut':
            for w in list(live): w.transport.abort()
        await asyncio.sleep(.05)
async def main():
    s=await asyncio.start_server(conn,'127.0.0.1',8378); await asyncio.gather(s.serve_forever(),watch())
asyncio.run(main())
