"""Fills the behaviour tests: @{13:NotesNavigation} becomes that declaration's name in the sources generated for chapter 13."""
import re,glob,os
T=os.path.dirname(os.path.abspath(__file__))+'/'; B=T+'project/app/src/'; H=B+'test/kotlin/hand/'
OUT=(os.environ.get('MANUAL_WORK') or T+'.work')+'/out/behaviours.txt'
os.makedirs(H,exist_ok=True)
def find(name,ch):
    for f in sorted(glob.glob(f'{B}main/kotlin/gen/ch{ch}/b*.kt')):
        s=open(f).read()
        if re.search(rf'^(?:(?:\w+|@\S+) )*(?:fun|val|class|object|interface)\s+(?:\w+\.)?{name}\b(?!\.)',s,re.M): return re.search(r'^package (\S+)',s,re.M)[1]
    raise SystemExit(f'missing {ch}:{name}')
open(H+'GenLog.kt','w').write(f'''package hand
import androidx.compose.runtime.Composable
object GenLog {{
  fun log() = {find('log','09')}.log
  @Composable fun Parent() = {find('Parent','09')}.Parent()
  @Composable fun Nav() = {find('NotesNavigation','13')}.NotesNavigation()
  @Composable fun Tabs() = {find('TabbedApp','13')}.TabbedApp()
  suspend fun list(b: String) = {find('NotesApi','19')}.NotesApi({find('Http','19')}.Http(b)).list()
  suspend fun get(b: String, p: String) = {find('Http','19')}.Http(b).request("GET", p)
}}
''')
open(H+'Behaviors.kt','w').write(open(T+'behaviours/Behaviors.kt.tmpl').read().replace('@OUT@',OUT))
t=open(T+'behaviours/Behaviors2.kt.tmpl').read().replace('@OUT@',OUT)
imps=f'import {find("toDestination","25")}.toDestination\nimport {find("pressScale","35")}.pressScale\n'
t=t.replace('with(@{25p:x}) { i.toD() }','i.toDestination()').replace('val d = @{35p:x}','').replace('d.m(Modifier)','Modifier.pressScale(remember { androidx.compose.foundation.interaction.MutableInteractionSource() })')
t=re.sub(r'@\{27:SyncWorker\}\(ctx, null\)','@{27:scheduleSync}(ctx)',t)
t=re.sub(r'@\{(\d+)(\w?):(\w+)\}',lambda m:(f'ch{m[1]}.side.{m[3]}' if m[2]=='s' else find(m[3],m[1])+'.'+m[3]),t)
t=t.replace('import kotlin.test.assertTrue','import kotlin.test.assertTrue\n'+imps)
open(H+'Behaviors2.kt','w').write(t)
