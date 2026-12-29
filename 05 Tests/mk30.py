s=open('e29.py').read()
a=s.index("        for m in('freeze','cut'):"); z=s.index("      finally:")
body='''        await g.wait_for_function("st&&apps.length&&ws&&ws.readyState===1",timeout=20000); await g.evaluate("go('watch')"); await g.wait_for_timeout(800)
        await g.evaluate("window.D=0;const o=drawWatch;drawWatch=()=>{D++;o()};document.querySelector('#rows').firstChild.id='keepme';document.querySelector('#watch').scrollTop=60")
        for m in('cut','freeze','cut'):
            link(m); await asyncio.sleep(2); link('ok'); await g.wait_for_function("ws&&ws.readyState===1&&!gone",timeout=20000); await asyncio.sleep(1.2)
            print(m,await g.evaluate("[D,!!document.querySelector('#keepme'),document.querySelector('#watch').scrollTop,feedRev===st.feed]"))
        await g.evaluate("appsWas='x';reconnect()"); await asyncio.sleep(2); print('changed apps redraw:',await g.evaluate("[D,!!document.querySelector('#keepme')]"))
'''
open('e30.py','w').write(s[:a]+body+s[z:])
