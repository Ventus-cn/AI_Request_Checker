<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ShieldCheck, BookOpen, Sun, Moon, ClipboardCheck, History, Upload, Play, RotateCcw, Send, Trash2, ArrowLeft, FileText, ChevronRight, CircleAlert, CheckCircle2, ScanSearch, Search, Sparkles, ArrowRight, FileCheck2, Download, Pencil, Save, Ban, UserCheck, RefreshCw, Database } from 'lucide-vue-next'
import AcceptanceResult from './components/AcceptanceResult.vue'

type Issue={id:string;type:string;severity:string;quote:string;location:string;explanation:string;missingConditions:string[];questions:string[];acceptanceCriteria:string[];relatedRoles:string[];reworkRisk:string}
type RagChunk={id:string;source:string;title:string;score:number;text:string}
type DocumentSource={fileName:string;visualCount:number;recognizedVisuals:number;visualKind:string;warnings:string[];promptTokens?:number;completionTokens?:number;totalTokens?:number}
type Report={document?:DocumentSource;summary:string;riskLevel:string;counts:{high:number;medium:number;low:number};issues:Issue[];promptVersion?:string;promptLabel?:string;promptChangeEffect?:string;versionLabel?:string;generatedAt?:string|null;timeKnown?:boolean;mockMode?:boolean;mockNotice?:string;ruleGenerated?:boolean;ruleNotice?:string;modelInfo?:{source?:string;sourceLabel?:string;aiMode?:string;model?:string|null;provider?:string|null;modelCalled?:boolean;reason?:string;rule?:string};rag?:{method:string;topK:number;resultCount:number;chunks:RagChunk[];context:string;answerRule:string};ragAnswer?:string;tokenUsage?:{promptTokens?:number;completionTokens?:number;totalTokens?:number;calls?:number}}
type Review={id:string;text:string;mode:string;createdAt:string;currentVersion?:number;report:Report;versions:Report[]}
type HistoryItem={number:number;id:string;createdAt:string;summary:string;riskLevel:string;counts:{high:number;medium:number;low:number}}
type AgentStep={index:number;tool:string;args:string;resultPreview:string;status:string;durationMs:number}
type AgentRun={taskId:string;status:string;answer:string;steps:AgentStep[];confirm?:{tool:string;impact:string};error?:string;model?:string;promptTokens?:number;completionTokens?:number;totalTokens?:number;modelCalls?:number}
type AgentTurn={id:number;question:string;run:AgentRun|null;loading:boolean}
type AcceptanceCriterion={id:string;title:string;given:string;when:string;then:string;sourceQuote:string;priority:string}
type AcceptanceTestSample={id:string;kind:string;input:string;expected:string;sourceQuote:string}
type AcceptanceReport={summary:string;requirementKind?:string;acceptanceCriteria:AcceptanceCriterion[];testSamples:AcceptanceTestSample[];openQuestions:string[];limits?:string[]}
type AcceptanceChecks={schemaOk:boolean;groundingOk:boolean;structureOk:boolean;coverageOk:boolean;messages:string[];constraints?:{token:string;clause:string;covered:boolean;coveredBy?:string|null}[];features?:{token:string;clause:string;covered:boolean;coveredBy?:string|null}[]}
type AcceptanceRun={runId:string;status:string;promptVersion:string;model:string;durationMs:number;usage:{promptTokens:number;completionTokens:number;totalTokens:number};report?:AcceptanceReport;checks?:AcceptanceChecks;attempts?:number;error?:string;errorCode?:string}
type AcceptanceSource={id:string;source:string;title:string;score:number;text:string}
type AcceptanceTask={taskId:string;reviewId?:string|null;status:string;statusLabel:string;phase:string;promptVersion:string;mode:string;model:string;degraded:boolean;degradeReason?:string;errorCode?:string;errorMessage?:string;retryable:boolean;duplicate:boolean;attempts:number;durationMs:number;promptTokens:number;completionTokens:number;createdAt?:string;startedAt?:string;finishedAt?:string;cancelRequested:boolean;decision:string;edited:boolean;saved:boolean;savedAt?:string;retryOf?:string;report?:AcceptanceReport;checks?:AcceptanceChecks;sources:AcceptanceSource[];actions:string[]}
type SavedAcceptance={saved:boolean;savedAt?:string;acceptance?:{taskId:string;mode:string;model:string;degraded:boolean;edited:boolean;report:AcceptanceReport;checks?:AcceptanceChecks;attempts?:number;promptTokens?:number;completionTokens?:number;totalTokens?:number}}

// ——— 外观主题：浅色 / 深色，记住选择；第一次访问跟随系统 ———
type ThemeName = 'light' | 'dark'
const THEME_KEY = 'review-theme'
const theme = ref<ThemeName>('light')
const themeQuery = window.matchMedia('(prefers-color-scheme: dark)')
function savedTheme(): ThemeName | null {
  try { const v = localStorage.getItem(THEME_KEY); return v === 'light' || v === 'dark' ? v : null } catch { return null }
}
function paintTheme(next: ThemeName) {
  theme.value = next
  const root = document.documentElement
  root.dataset.theme = next
  root.style.colorScheme = next
  const meta = document.querySelector('meta[name="theme-color"]')
  if (meta) meta.setAttribute('content', next === 'dark' ? '#15140f' : '#f4f0e7')
}
function pickTheme(next: ThemeName) {
  paintTheme(next)
  try { localStorage.setItem(THEME_KEY, next) } catch { /* 隐私模式下只在本页生效 */ }
}
function followSystemTheme(event: MediaQueryListEvent) {
  if (!savedTheme()) paintTheme(event.matches ? 'dark' : 'light')
}
paintTheme(savedTheme() ?? (themeQuery.matches ? 'dark' : 'light'))
themeQuery.addEventListener('change', followSystemTheme)
onUnmounted(() => themeQuery.removeEventListener('change', followSystemTheme))

const API=import.meta.env.VITE_API_BASE_URL||'http://localhost:8080/api'
const guideOpen=ref(false)
const page=ref<'home'|'review'|'result'|'history'|'agent'|'acceptance'>('home'); const text=ref(''); const mode=ref('全面审查'); const promptVersion=ref('revised'); const loading=ref(false); const uploading=ref(false); const error=ref(''); const fileName=ref(''); const current=ref<Review|null>(null); const history=ref<HistoryItem[]>([]); const filter=ref('all'); const question=ref(''); const selectedIssueId=ref('')
const typeNames:Record<string,string>={ambiguous_term:'模糊表达',missing_boundary:'边界缺口',conflict:'需求冲突',permission:'角色权限',testability:'可测试性',security:'安全风险',operational:'运营异常',out_of_scope:'超出范围'}
// ——— 版本轨迹与只读回看（A）：activeVersion=null 表示当前版本，否则为 versions[] 的下标 ———
type VersionItem={key:string;label:string;time:string;active:boolean;index:number|null}
const EMPTY_REPORT:Report={summary:'',riskLevel:'low',counts:{high:0,medium:0,low:0},issues:[]}
const activeVersion=ref<number|null>(null)
const activeReport=computed<Report|null>(()=>{const c=current.value;if(!c)return null;const i=activeVersion.value;if(i===null)return c.report;return c.versions?.[i]||null})
const shownReport=computed<Report>(()=>activeReport.value||EMPTY_REPORT)
const readonlyView=computed(()=>activeVersion.value!==null)
const mockOn=computed(()=>shownReport.value.mockMode===true)
const ruleOn=computed(()=>shownReport.value.ruleGenerated===true)
const ruleNoticeText=computed(()=>shownReport.value.mockNotice||shownReport.value.ruleNotice||'当前为规则演示报告，不代表真实模型判断')
const ruleChipText=computed(()=>mockOn.value?'规则演示模式（Mock）':'规则判断（未调用模型）')
const modelLine=computed(()=>{
  const m=shownReport.value.modelInfo
  if(!m)return '生成来源：历史未知'
  if(m.modelCalled)return `模型：${m.model||'未知'}${m.provider?' · '+m.provider:''}`
  if(m.source==='mock'||m.source==='mock_followup')return '生成来源：规则演示（Mock，未调用模型）'
  return '生成来源：规则判断（未调用模型）'
})
function reportShapeOk(r:any):boolean{
  if(!r||typeof r!=='object')return false
  if(typeof r.summary!=='string')return false
  if(r.riskLevel!=='high'&&r.riskLevel!=='medium'&&r.riskLevel!=='low')return false
  if(!r.counts||typeof r.counts!=='object'||Array.isArray(r.counts))return false
  if(!Array.isArray(r.issues))return false
  return true
}
const reportOk=computed(()=>reportShapeOk(activeReport.value))
const versionTotal=computed(()=>{const c=current.value;if(!c)return 1;return Math.max(c.currentVersion||0,(c.versions?.length||0)+1)})
const currentVersionLabel=computed(()=>{const c=current.value;if(!c)return 'v1';return c.report?.versionLabel||'v'+versionTotal.value})
function versionTime(r?:Report|null):string{
  if(!r||r.timeKnown===false||!r.generatedAt)return '历史时间未知'
  const d=new Date(r.generatedAt);return isNaN(d.getTime())?'历史时间未知':d.toLocaleString('zh-CN',{hour12:false})
}
const versionTrack=computed<VersionItem[]>(()=>{
  const c=current.value;if(!c)return []
  const items:VersionItem[]=[]
  ;(c.versions||[]).forEach((r,i)=>{items.push({key:'h'+i,label:r.versionLabel||'v'+(i+1),time:versionTime(r),active:activeVersion.value===i,index:i})})
  items.push({key:'cur',label:c.report?.versionLabel||'v'+versionTotal.value,time:versionTime(c.report),active:activeVersion.value===null,index:null})
  return items
})
const shownVersionLabel=computed(()=>{const i=activeVersion.value;if(i===null)return currentVersionLabel.value;return current.value?.versions?.[i]?.versionLabel||'v'+(i+1)})
const shownVersionTime=computed(()=>versionTime(activeReport.value))
function openVersion(index:number|null){
  const c=current.value;if(!c)return
  const target=index===null?c.report:c.versions?.[index]
  if(!target){error.value='该历史版本不可用';return}
  activeVersion.value=index;filter.value='all'
  if(!reportShapeOk(target)){error.value='报告结构异常，已停止渲染，请重新审查';selectedIssueId.value='';return}
  error.value='';selectedIssueId.value=target.issues[0]?.id||''
}
function backToCurrent(){openVersion(null)}
const visibleIssues=computed<Issue[]>(()=>{const r=activeReport.value;if(!r||!Array.isArray(r.issues))return [];return r.issues.filter(i=>filter.value==='all'||i.type===filter.value)})
const selectedIssue=computed<Issue|null>(()=>visibleIssues.value.find(i=>i.id===selectedIssueId.value)||visibleIssues.value[0]||null)
const riskLabel=(x:string)=>x==='high'?'高风险':x==='medium'?'中风险':'低风险'
const fmtToken=(n?:number|null)=>Number(n||0).toLocaleString('zh-CN')
const tokenText=(prompt?:number|null,completion?:number|null,total?:number|null,calls?:number|null)=>{
  const p=Number(prompt||0), c=Number(completion||0), t=Number(total==null?p+c:total)
  return `本次 Token 消耗：${fmtToken(t)}（输入 ${fmtToken(p)} / 输出 ${fmtToken(c)}${calls ? ` · ${calls} 次模型调用` : ''}）`
}
const docTokenLine=(d?:DocumentSource|null)=>d&&d.totalTokens?`图片识别 Token 消耗：${fmtToken(d.totalTokens)}（输入 ${fmtToken(d.promptTokens)} / 输出 ${fmtToken(d.completionTokens)}）`:''
const reportTokenText=computed(()=>{
  const r=shownReport.value
  if(r.tokenUsage)return tokenText(r.tokenUsage.promptTokens,r.tokenUsage.completionTokens,r.tokenUsage.totalTokens,r.tokenUsage.calls)
  if(!r.modelInfo)return 'Token 消耗：历史未记录'
  if(r.modelInfo.modelCalled)return 'Token 消耗：历史报告未记录'
  return 'Token 消耗：0（未调用模型）'
})
const issueTypes=computed(()=>Object.entries(typeNames).filter(([key])=>activeReport.value?.issues?.some?.(i=>i.type===key)))
async function request(path:string,options:RequestInit={}){
  let res:Response
  try{
    res=await fetch(API+path,options)
  }catch{
    throw new Error('无法连接后端服务：请确认后端已启动（端口 8080），稍等几秒后重试；如果后端窗口报错，请把报错发给测试组织者。')
  }
  const data=await res.json().catch(()=>({error:'服务器返回无效内容'}))
  if(!res.ok){const err:any=new Error(data.error||'请求失败');err.code=data.code;err.requestId=data.requestId;err.status=res.status;err.actions=data.actions;throw err}
  return data
}
function errorText(e:any){
  const base=e instanceof Error?e.message:String(e??'请求失败')
  const extra=[e?.code?'错误码 '+e.code:'',e?.requestId?'请求编号 '+e.requestId:''].filter(Boolean).join(' · ')
  return extra?`${base}（${extra}）`:base
}
const documentSource=ref<DocumentSource|null>(null); const exporting=ref(''); const removing=ref('')
const extractedText=ref(''); const hasExtracted=ref(false)
const textEdited=computed(()=>hasExtracted.value&&text.value!==extractedText.value)
function restoreExtracted(){text.value=extractedText.value;ElMessage.success('已恢复识别原文')}
async function upload(file:any){
  if(uploading.value)return
  uploading.value=true;error.value=''
  try{
    if(file.size>50*1024*1024)throw new Error('文件不能超过 50 MB')
    const form=new FormData();form.append('file',file.raw)
    const data=await request('/reviews/upload',{method:'POST',body:form})
    text.value=data.text||'';fileName.value=data.fileName;documentSource.value=data.document;extractedText.value=data.text||'';hasExtracted.value=true;activeVersion.value=null
    ElMessage.success(data.document?.warnings?.length?'文件已解析，请留意识别范围提示':'文档已就绪')
  }catch(e:any){error.value=errorText(e)}finally{uploading.value=false}
}
async function exportPdf(id:string){
  if(exporting.value)return
  exporting.value=id;error.value=''
  try{
    const response=await fetch(`${API}/reviews/${id}/report.pdf`)
    if(!response.ok){const data=await response.json().catch(()=>({error:'PDF 导出失败'}));throw new Error(data.error||'PDF 导出失败')}
    const blob=await response.blob()
    if(!blob.type.includes('application/pdf'))throw new Error('服务器没有返回 PDF 文件')
    const url=URL.createObjectURL(blob);const link=document.createElement('a')
    link.href=url;link.download=`需求审查报告-${id.slice(0,8)}.pdf`;document.body.appendChild(link);link.click();link.remove()
    setTimeout(()=>URL.revokeObjectURL(url),1000)
    ElMessage.success('PDF 报告已导出')
  }catch(e:any){error.value=errorText(e)}finally{exporting.value=''}
}
function applyReview(result:Review){
  current.value=result;activeVersion.value=null;filter.value='all'
  if(!reportShapeOk(result?.report)){error.value='报告结构异常，已停止渲染，请重新审查';selectedIssueId.value='';return}
  selectedIssueId.value=result.report.issues[0]?.id||''
}
async function review(){
  if(loading.value)return
  if(!text.value.trim()){error.value='请先输入或上传需求文本';return}
  if(text.value.length>100000){error.value='需求文本不能超过 100000 个字符';return}
  loading.value=true;error.value=''
  try{
    const result=await request('/reviews',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({text:text.value,mode:mode.value,promptVersion:promptVersion.value,document:documentSource.value})}) as Review
    applyReview(result);page.value='result'
  }catch(e:any){error.value=errorText(e)}finally{loading.value=false}
}
async function follow(){
  if(loading.value)return
  if(activeVersion.value!==null){error.value='回看历史版本时不能追问，请先返回当前版本';return}
  const reviewId=current.value?.id
  if(!question.value.trim()||!reviewId){error.value='追问内容不能为空';return}
  loading.value=true;error.value=''
  try{
    const result=await request(`/reviews/${reviewId}/follow-up`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({question:question.value})}) as Review
    applyReview(result);question.value=''
    if(reportOk.value)ElMessage.success('新版本已生成')
  }catch(e:any){error.value=errorText(e)}finally{loading.value=false}
}
async function loadHistory(){try{history.value=await request('/reviews')}catch(e:any){if(page.value!=='home')error.value=errorText(e)}}
async function openHistory(id:string){
  if(loading.value)return
  loading.value=true;error.value=''
  try{
    const result=await request(`/reviews/${id}`) as Review
    applyReview(result)
    text.value=result.text||''
    documentSource.value=result.report?.document||null
    fileName.value=documentSource.value?.fileName||''
    extractedText.value='';hasExtracted.value=false
    if(result.mode)mode.value=result.mode
    promptVersion.value=result.report?.promptVersion==='original'?'original':'revised'
    page.value='result'
  }catch(e:any){error.value=errorText(e)}finally{loading.value=false}
}
async function acceptanceFromHistory(id:string){
  if(loading.value||acBusy.value)return
  page.value='acceptance'
  await loadHistory()
  await acChooseArchive(id)
}
async function remove(id:string){
  if(removing.value||loading.value)return
  try{await ElMessageBox.confirm('删除后不可恢复，确认删除？','删除审查档案',{type:'warning',confirmButtonText:'删除',cancelButtonText:'取消'})}catch{return}
  removing.value=id;error.value=''
  try{
    await request(`/reviews/${id}`,{method:'DELETE'})
    if(current.value?.id===id){current.value=null;activeVersion.value=null;question.value='';page.value='history'}
    if(acSelectedReviewId.value===id)acStartOver()
    await loadHistory();ElMessage.success('档案已删除，编号已重排')
  }catch(e:any){error.value=errorText(e)}finally{removing.value=''}
}
function reset(){text.value='';fileName.value='';documentSource.value=null;current.value=null;selectedIssueId.value='';error.value='';extractedText.value='';hasExtracted.value=false;activeVersion.value=null;question.value='';acStopPoll();acTask.value=null;acTaskList.value=[];acSaved.value=null;acEditMode.value=false;acDraft.value=null;acNotice.value='';acError.value='';page.value='review'}
function editAgain(){
  const c=current.value;if(!c)return
  text.value=c.text;documentSource.value=c.report?.document||null;fileName.value=documentSource.value?.fileName||''
  extractedText.value='';hasExtracted.value=false;activeVersion.value=null
  if(c.mode)mode.value=c.mode
  promptVersion.value=c.report?.promptVersion==='original'?'original':'revised'
  page.value='review'
}
function selectIssue(id:string){selectedIssueId.value=id}
const agentQuestion=ref(''); const agentTurns=ref<AgentTurn[]>([]); const agentLoading=ref(false); const agentScroll=ref<HTMLElement|null>(null)
let agentTurnSeq=0
const agentStatus=(s:string)=>s==='SUCCESS'?'已完成':s==='NEED_CONFIRM'?'等待确认':s==='DENIED'?'已取消':s==='STEP_LIMIT'?'达到步数上限':s==='TIMEOUT'?'超时终止':s==='CHECK_FAILED'?'校验未通过':'失败'
async function scrollAgentToBottom(){
  await nextTick()
  const box=agentScroll.value
  if(box) box.scrollTop=box.scrollHeight
}
function resetAgentChat(){
  if(agentLoading.value)return
  agentTurns.value=[]; agentQuestion.value=''; error.value=''
}
function onAgentEnter(e:KeyboardEvent){
  if(e.isComposing)return
  e.preventDefault()
  void askAgent()
}
async function askAgent(){
  if(agentLoading.value)return
  const q=agentQuestion.value.trim()
  if(!q){error.value='请输入问题';return}
  error.value=''
  agentTurns.value.push({id:++agentTurnSeq,question:q,run:null,loading:true})
  const turn=agentTurns.value[agentTurns.value.length-1]
  agentQuestion.value=''
  agentLoading.value=true
  void scrollAgentToBottom()
  try{
    const r=await request('/agent/runs',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({question:q})}) as AgentRun
    turn.run=r
    void scrollAgentToBottom()
    if(r.status==='NEED_CONFIRM')await decideAgent(turn)
    void loadHistory()
  }catch(e:any){error.value=errorText(e)}finally{turn.loading=false;agentLoading.value=false;await scrollAgentToBottom()}
}
async function decideAgent(turn:AgentTurn){
  const run=turn.run
  if(!run?.confirm)return
  const impact=run.confirm.impact||'该操作会修改数据'
  let approved=true
  try{ await ElMessageBox.confirm(impact,'需要人工确认',{type:'warning',confirmButtonText:'允许执行',cancelButtonText:'拒绝'}) }catch{ approved=false }
  try{
    const r=await request(`/agent/runs/${run.taskId}/confirm`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({approved})}) as AgentRun
    turn.run=r
    void scrollAgentToBottom()
    if(r.status==='NEED_CONFIRM')await decideAgent(turn)
  }catch(e:any){error.value=errorText(e)}
}
const acText=ref(''); const acRun=ref<AcceptanceRun|null>(null); const acLoading=ref(false); const acScroll=ref<HTMLElement|null>(null)
const acSamples=[
  {label:'正常需求',text:'用户可以上传 DOCX 或 PDF 格式的需求文档，单个文件不超过 10MB。上传后系统解析正文和内嵌图片，解析时间不超过 60 秒。文件超过 10MB 或格式不支持时，页面提示具体原因并拒绝上传。扫描版 PDF 需要调用视觉模型识别，识别失败的页面应在结果中标注未识别范围。'},
  {label:'信息不足',text:'用户可以上传文件然后得到结果。'},
  {label:'超出范围',text:'帮我采购 20 台服务器，要求报价最低的供应商，并在本周内完成付款审批。服务器到货后由行政部分配给各项目组。'}
]
const acStatus=(s:string)=>s==='SUCCESS'?'已生成':s==='FAILED'?'生成失败':s==='CHECK_FAILED'?'校验未通过':s==='OUT_OF_SCOPE'?'超出范围':s==='REFUSED'?'已拒绝':s
const acKind=(k?:string)=>k==='insufficient'?'信息不足':k==='out_of_scope'?'超出范围':k==='normal'?'正常需求':'未标注'
const acRunMeta=computed(()=>{const r=acRun.value;if(!r)return[];const m:string[]=[];if(r.model)m.push('模型 '+r.model);if(r.usage)m.push(tokenText(r.usage.promptTokens,r.usage.completionTokens,r.usage.totalTokens));if(r.attempts)m.push('尝试 '+r.attempts+' 次');m.push('耗时 '+(r.durationMs/1000).toFixed(1)+' 秒');return m})
async function scrollAcToTop(){
  await nextTick()
  if(acScroll.value) acScroll.value.scrollTop=0
  window.scrollTo(0,0)
}
function resetAcceptance(){
  if(acLoading.value)return
  acText.value=''; acRun.value=null; error.value=''
}
async function generateAcceptance(){
  if(acLoading.value)return
  if(!acText.value.trim()){error.value='请先输入需求原文';return}
  if(acText.value.length>100000){error.value='需求文本不能超过 100000 个字符';return}
  acLoading.value=true;error.value=''
  try{
    const result=await request('/acceptance/runs',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({text:acText.value,promptVersion:'revised',mode:'model'})}) as AcceptanceRun
    acRun.value=result
    if(result.status==='SUCCESS'&&result.report)acText.value=''
    await scrollAcToTop()
  }catch(e:any){error.value=errorText(e)}finally{acLoading.value=false}
}
const AC_ERRORS:Record<string,string>={
  INPUT_INVALID:'输入不合法：需求原文为空或超过 100000 字，请修改后重试。',
  MODEL_TIMEOUT:'模型调用超时：本次没有可用结果，可重试或改用规则流程。',
  MODEL_UNAVAILABLE:'模型暂不可用：密钥或通道异常，可改用规则流程或转人工。',
  MODEL_ERROR:'模型调用失败：本次没有可用结果，可重试或改用规则流程。',
  OUTPUT_INVALID:'模型输出不符合约定格式：本次结果已丢弃，可重试。',
  CHECK_FAILED:'结果未通过程序检查：引用或覆盖不完整，可修改后保存或重试。',
  SCOPE_REJECTED:'输入不是软件需求：已在调用模型前拒绝，未产生模型费用。',
  CANCELLED:'任务已取消：返回结果已丢弃，可重新发起。',
  TASK_NOT_FOUND:'任务不存在或已过保留期（30 天），请重新发起。',
  TASK_FINISHED:'任务已结束，无法取消。',
  TASK_NOT_READY:'只有“已生成”的结果才能保存到档案。',
  TASK_NOT_EDITABLE:'当前状态不能编辑，请重新生成或转人工。',
  ALREADY_SAVED:'结果已保存到档案，需先在档案中清除后再放弃。',
  QUEUE_FULL:'排队任务过多，请稍后重试或改用规则流程。',
  NO_REVIEW:'该任务不是从审查档案发起的，无法保存到档案。'
}
const acErrorText=(e:any)=>{const extra=[e?.code?'错误码 '+e.code:'',e?.requestId?'请求编号 '+e.requestId:''].filter(Boolean).join(' · ');const base=e?.message||AC_ERRORS[e?.code]||'生成失败，请重试';return extra?`${base}（${extra}）`:base}
const acTask=ref<AcceptanceTask|null>(null); const acTaskList=ref<AcceptanceTask[]>([]); const acSaved=ref<SavedAcceptance|null>(null)
const acBusy=ref(false); const acNotice=ref(''); const acError=ref(''); const acEditMode=ref(false); const acDraft=ref<AcceptanceReport|null>(null)
const acSelectedReviewId=ref<string|null>(null)
const acSelectedArchive=computed(()=>history.value.find(h=>h.id===acSelectedReviewId.value)||null)
const acQuestionsText=ref(''); const acLimitsText=ref(''); const acNow=ref(Date.now())
let acPollTimer:number|null=null; let acTickTimer:number|null=null
const acIsActive=(t:AcceptanceTask|null)=>!!t&&(t.status==='QUEUED'||t.status==='RUNNING')
const acChecksPass=(c?:AcceptanceChecks)=>!!c&&c.schemaOk&&c.groundingOk&&c.structureOk&&c.coverageOk
const acNextStep=computed(()=>{
  const s=acTask.value?.status
  if(s==='QUEUED')return '任务已排队，等待后台开始；可取消。'
  if(s==='RUNNING')return '正在后台生成；模型返回前不显示假进度，可取消或等待。'
  if(s==='SUCCEEDED')return '结果已生成：先核对引用与来源约束覆盖，再编辑，或直接保存到档案。'
  if(s==='CHECK_FAILED')return '程序检查未通过：可编辑修正、重新生成，或转人工补齐。'
  if(s==='FAILED')return '生成失败：可重试、改用规则流程，或转人工填写。'
  if(s==='REFUSED')return '输入不是软件需求：请修改原文后重试，或转人工。'
  if(s==='CANCELLED')return '已取消，没有可用结果：可重新生成。'
  return ''
})
const acTaskKey=(reviewId:string)=>'acceptanceTask:'+reviewId
const acElapsed=computed(()=>{const t=acTask.value;if(!t)return 0;if(!acIsActive(t))return Math.max(0,Math.round((t.durationMs||0)/1000));const start=t.startedAt?Date.parse(t.startedAt.replace(' ','T')):t.createdAt?Date.parse(t.createdAt.replace(' ','T')):Date.now();return Math.max(0,Math.floor((acNow.value-start)/1000))})
const acTaskMeta=computed(()=>{const t=acTask.value;if(!t)return[];const m:string[]=[];if(t.model)m.push('模型 '+t.model);if(t.mode)m.push('模式 '+t.mode);if(t.attempts)m.push('尝试 '+t.attempts+' 次');if(t.promptTokens||t.completionTokens)m.push(tokenText(t.promptTokens,t.completionTokens));if(t.durationMs)m.push('耗时 '+(t.durationMs/1000).toFixed(1)+' 秒');if(t.edited)m.push('已人工修改');return m})
function acStopPoll(){if(acPollTimer!==null){window.clearInterval(acPollTimer);acPollTimer=null}}
function acStartPoll(){if(acPollTimer!==null)return;acPollTimer=window.setInterval(()=>{void acRefreshTask()},1200)}
async function acRefreshTask(){
  const cur=acTask.value;if(!cur)return
  try{
    const fresh=await request(`/acceptance/tasks/${cur.taskId}`) as AcceptanceTask
    acTask.value=fresh
    if(acIsActive(fresh))acStartPoll()
    else{acStopPoll();if(fresh.reviewId)await acLoadTaskList(fresh.reviewId)}
  }catch(e:any){
    acStopPoll();acError.value=acErrorText(e)
    if(e?.code==='TASK_NOT_FOUND'){acTask.value=null;if(cur.reviewId)localStorage.removeItem(acTaskKey(cur.reviewId))}
  }
}
async function acLoadTaskList(reviewId:string){try{acTaskList.value=await request('/acceptance/tasks?reviewId='+encodeURIComponent(reviewId)) as AcceptanceTask[]}catch{acTaskList.value=[]}}
async function acLoadForReview(reviewId:string){
  acTask.value=null;acTaskList.value=[];acEditMode.value=false;acDraft.value=null;acNotice.value='';acError.value='';acStopPoll()
  try{acSaved.value=await request(`/reviews/${reviewId}/acceptance`) as SavedAcceptance}catch{acSaved.value=null}
  await acLoadTaskList(reviewId)
  const stored=localStorage.getItem(acTaskKey(reviewId));let target:AcceptanceTask|null=null
  if(stored){try{target=await request('/acceptance/tasks/'+stored) as AcceptanceTask}catch{localStorage.removeItem(acTaskKey(reviewId))}}
  if(!target){
    const active=acTaskList.value.find(t=>acIsActive(t))
    // 本地没有任务编号时：有进行中的任务就恢复它；否则若档案里已保存验收标准，优先展示已保存结果，而不是最近一次（可能失败的）任务。
    if(active)target=active
    else if(!(acSaved.value&&acSaved.value.saved))target=acTaskList.value[0]||null
  }
  acTask.value=target
  if(acIsActive(target))acStartPoll()
}
async function acChooseArchive(id:string){
  if(acLoading.value||acBusy.value)return
  if(acIsActive(acTask.value)&&acTask.value?.reviewId!==id){ElMessage.warning('当前验收任务还在生成，请等待完成或先取消');return}
  acSelectedReviewId.value=id
  acRun.value=null
  error.value=''
  await acLoadForReview(id)
  await scrollAcToTop()
}
function acStartOver(){
  if(acLoading.value||acBusy.value)return
  acStopPoll()
  acRun.value=null;acText.value=''
  acSelectedReviewId.value=null
  acTask.value=null;acTaskList.value=[];acSaved.value=null
  acEditMode.value=false;acDraft.value=null;acNotice.value='';acError.value='';error.value=''
}
async function acGenerate(){
  const reviewId=acSelectedReviewId.value;if(!reviewId){acError.value='请先在档案库列表中选择一份档案';return}
  if(acBusy.value)return
  if(acIsActive(acTask.value))return
  acBusy.value=true;acError.value='';acNotice.value=''
  try{
    acRun.value=null
    const t=await request('/acceptance/tasks',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({reviewId,promptVersion:'revised',mode:'model'})}) as AcceptanceTask
    acTask.value=t;acEditMode.value=false;localStorage.setItem(acTaskKey(reviewId),t.taskId)
    acNotice.value=t.duplicate?'已有进行中的任务，已恢复该任务（重复提交未新建任务）':'任务已提交，正在后台生成'
    if(acIsActive(t))acStartPoll()
    await acLoadTaskList(reviewId)
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
async function acCancel(){
  const t=acTask.value;if(!t)return
  acBusy.value=true
  try{
    acTask.value=await request(`/acceptance/tasks/${t.taskId}/cancel`,{method:'POST'}) as AcceptanceTask
    acNotice.value='已请求取消：排队任务立即取消，处理中的任务会在当前模型调用返回后丢弃结果'
    acStartPoll()
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
async function acRetry(){
  const t=acTask.value;if(!t)return
  acBusy.value=true;acError.value=''
  try{
    const fresh=await request(`/acceptance/tasks/${t.taskId}/retry`,{method:'POST'}) as AcceptanceTask
    acTask.value=fresh;if(fresh.reviewId)localStorage.setItem(acTaskKey(fresh.reviewId),fresh.taskId)
    acNotice.value='已创建新的重试任务，原任务与失败原因保留可追溯'
    acStartPoll();if(fresh.reviewId)await acLoadTaskList(fresh.reviewId)
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
async function acFallback(){
  const t=acTask.value;if(!t)return
  acBusy.value=true;acError.value=''
  try{
    const fresh=await request(`/acceptance/tasks/${t.taskId}/fallback`,{method:'POST'}) as AcceptanceTask
    acTask.value=fresh;if(fresh.reviewId)localStorage.setItem(acTaskKey(fresh.reviewId),fresh.taskId)
    acNotice.value='模型不可用，已用规则流程生成本地结果（非 AI），请人工补全后再保存'
    if(fresh.reviewId)await acLoadTaskList(fresh.reviewId)
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
async function acHandoff(){
  const t=acTask.value;if(!t)return
  acBusy.value=true;acError.value=''
  try{
    const fresh=await request(`/acceptance/tasks/${t.taskId}/handoff`,{method:'POST'}) as AcceptanceTask
    acTask.value=fresh;if(fresh.reviewId)localStorage.setItem(acTaskKey(fresh.reviewId),fresh.taskId)
    if(fresh.reviewId)await acLoadTaskList(fresh.reviewId)
    acBeginEdit();acNotice.value='已转人工：请补齐验收标准与测试样例，保存后由你确认结果'
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
function acBeginEdit(){
  const r=acTask.value?.report;if(!r)return
  acDraft.value=JSON.parse(JSON.stringify(r)) as AcceptanceReport
  acQuestionsText.value=(r.openQuestions||[]).join('\n')
  acLimitsText.value=(r.limits||[]).join('\n')
  acEditMode.value=true
  acNotice.value=acTask.value?.mode==='manual'?'人工填写：至少保留一条验收标准与一类测试样例':'修改保存后会重新做程序检查，引用不匹配会明确标出'
}
function acCancelEdit(){acEditMode.value=false;acDraft.value=null}
function acAddCriterion(){const d=acDraft.value;if(!d)return;d.acceptanceCriteria.push({id:'AC-'+(d.acceptanceCriteria.length+1),title:'',given:'',when:'',then:'',sourceQuote:'',priority:'must'})}
function acRemoveCriterion(i:number){acDraft.value?.acceptanceCriteria.splice(i,1)}
function acAddSample(){const d=acDraft.value;if(!d)return;d.testSamples.push({id:'TS-'+(d.testSamples.length+1),kind:'normal',input:'',expected:'',sourceQuote:''})}
function acRemoveSample(i:number){acDraft.value?.testSamples.splice(i,1)}
async function acSaveEdit(){
  const t=acTask.value;const d=acDraft.value;if(!t||!d)return
  d.openQuestions=acQuestionsText.value.split('\n').map(x=>x.trim()).filter(Boolean)
  d.limits=acLimitsText.value.split('\n').map(x=>x.trim()).filter(Boolean)
  acBusy.value=true;acError.value=''
  try{
    const fresh=await request(`/acceptance/tasks/${t.taskId}/result`,{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify({report:d})}) as AcceptanceTask
    acTask.value=fresh;acEditMode.value=false;acDraft.value=null
    acNotice.value=acChecksPass(fresh.checks)?'修改已保存，程序检查通过':'修改已保存，但仍有检查项未通过，请核对引用与覆盖'
    if(fresh.reviewId)await acLoadTaskList(fresh.reviewId)
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
async function acApply(){
  const t=acTask.value;if(!t)return
  acBusy.value=true;acError.value=''
  try{
    const res=await request(`/acceptance/tasks/${t.taskId}/apply`,{method:'POST'}) as {task:AcceptanceTask;reviewId:string}
    acTask.value=res.task
    if(res.reviewId){acSaved.value=await request(`/reviews/${res.reviewId}/acceptance`) as SavedAcceptance;localStorage.setItem(acTaskKey(res.reviewId),res.task.taskId)}
    acNotice.value='已保存到审查档案，刷新页面或重新打开档案仍可读取'
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
async function acDiscard(){
  const t=acTask.value;if(!t)return
  try{await ElMessageBox.confirm('放弃后结果不再作为交付内容，任务记录仍保留用于追溯。确认放弃？','放弃结果',{type:'warning',confirmButtonText:'放弃结果',cancelButtonText:'保留'})}catch{return}
  acBusy.value=true
  try{
    acTask.value=await request(`/acceptance/tasks/${t.taskId}/discard`,{method:'POST'}) as AcceptanceTask
    acNotice.value='已放弃本次结果，任务记录保留用于追溯'
  }catch(e:any){acError.value=acErrorText(e)}finally{acBusy.value=false}
}
function acOpenTask(t:AcceptanceTask){
  acTask.value=t;acEditMode.value=false;acDraft.value=null;acNotice.value='';acError.value=''
  if(t.reviewId)localStorage.setItem(acTaskKey(t.reviewId),t.taskId)
  if(acIsActive(t))acStartPoll();else acStopPoll()
}
onMounted(()=>{acTickTimer=window.setInterval(()=>{acNow.value=Date.now()},1000);loadHistory()})
onUnmounted(()=>{if(acTickTimer!==null)window.clearInterval(acTickTimer);acStopPoll()})
</script>
<template>
<div class="app-shell">
  <aside class="sidebar">
    <button class="brand brand-button" @click="page='home'" aria-label="返回首页"><div class="brand-mark"><ShieldCheck :size="19"/></div><div><strong>审查台</strong><span>需求质量工作台</span></div></button>
    <div class="workspace-label">工作区</div>
    <button class="side-link" :class="{active:page==='review'||page==='result'}" @click="page='review'"><ClipboardCheck :size="17"/><span>新建审查</span></button>
    <button class="side-link" :class="{active:page==='history'}" @click="page='history';loadHistory()"><History :size="17"/><span>审查档案</span><small>{{history.length}}</small></button>
    <button class="side-link" :class="{active:page==='agent'}" @click="page='agent'"><Sparkles :size="17"/><span>档案分析</span></button>
    <button class="side-link" :class="{active:page==='acceptance'}" @click="page='acceptance';loadHistory()"><FileCheck2 :size="17"/><span>验收标准</span></button>
    <div class="sidebar-foot"><div class="status-dot"></div><div><b>本地运行</b><span>数据保存在本机</span></div></div>
  </aside>
  <main class="main-shell">
    <header class="topbar">
      <div class="topbar-title">
        <span class="crumb">{{page==='home'?'需求质量工作台':'工作区 / '+(page==='history'?'审查档案':page==='result'?'审查报告':page==='acceptance'?'验收标准生成':page==='agent'?'档案分析':'新建审查')}}</span>
        <h1>{{page==='home'?'AI 需求歧义审查器':page==='history'?'审查档案':page==='result'?'需求质量报告':page==='acceptance'?'验收标准生成':page==='agent'?'档案分析':'开始一次需求审查'}}</h1>
      </div>
      <div class="top-meta">
        <span class="secure"><CheckCircle2 :size="14"/>后端密钥隔离</span>
        <div class="theme-switch" role="group" aria-label="外观主题">
          <button type="button" class="theme-option" :class="{active:theme==='light'}" :aria-pressed="theme==='light'" title="切换到浅色" @click="pickTheme('light')"><Sun :size="14"/><span>浅色</span></button>
          <button type="button" class="theme-option" :class="{active:theme==='dark'}" :aria-pressed="theme==='dark'" title="切换到深色" @click="pickTheme('dark')"><Moon :size="14"/><span>深色</span></button>
        </div>
      </div>
    </header>
    <section v-if="page==='home'" class="home-page content">
      <div class="home-hero">
        <div class="home-copy">
          <div class="eyebrow">需求质量审查</div>
          <h2>把需求说清楚，<br/><em>再进入开发。</em></h2>
          <p>上传或粘贴需求文档，找出含糊、冲突与遗漏。每条发现都附原文证据，还可以继续生成可验收的测试标准。</p>
          <div class="hero-actions">
            <button class="hero-primary" @click="page='review'">开始一次审查 <ArrowRight :size="16"/></button>
            <button class="hero-secondary" @click="guideOpen=true"><BookOpen :size="15"/>快速上手</button>
          </div>
        </div>
        <aside class="hero-mark" aria-label="审查台应用标志">
          <div class="hero-mark-stage" aria-hidden="true">
            <span class="hero-mark-orbit"></span>
            <span class="hero-mark-orbit is-outer"></span>
            <svg class="hero-mark-spark is-left" viewBox="0 0 24 24"><path d="M12 1.5c.8 6.2 4.3 9.7 10.5 10.5C16.3 12.8 12.8 16.3 12 22.5 11.2 16.3 7.7 12.8 1.5 12 7.7 11.2 11.2 7.7 12 1.5Z"/></svg>
            <svg class="hero-mark-spark is-right" viewBox="0 0 24 24"><path d="M12 1.5c.8 6.2 4.3 9.7 10.5 10.5C16.3 12.8 12.8 16.3 12 22.5 11.2 16.3 7.7 12.8 1.5 12 7.7 11.2 11.2 7.7 12 1.5Z"/></svg>
            <svg class="hero-app-icon" viewBox="0 0 240 240">
              <defs>
                <linearGradient id="hero-app-bg" x1="34" y1="18" x2="212" y2="236" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#c76a49"/>
                  <stop offset=".46" stop-color="#ab4930"/>
                  <stop offset="1" stop-color="#7e2a16"/>
                </linearGradient>
                <radialGradient id="hero-app-glow" cx="0" cy="0" r="1" gradientUnits="userSpaceOnUse" gradientTransform="translate(69 43) rotate(52) scale(176)">
                  <stop stop-color="#ffd6ac" stop-opacity=".42"/>
                  <stop offset="1" stop-color="#ffd6ac" stop-opacity="0"/>
                </radialGradient>
                <linearGradient id="hero-app-paper" x1="70" y1="54" x2="151" y2="200" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#fffaf0"/>
                  <stop offset="1" stop-color="#f5dfc8"/>
                </linearGradient>
                <linearGradient id="hero-app-seal" x1="132" y1="126" x2="207" y2="205" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#8d321d"/>
                  <stop offset="1" stop-color="#692213"/>
                </linearGradient>
              </defs>
              <rect width="240" height="240" rx="57" fill="url(#hero-app-bg)"/>
              <rect width="240" height="240" rx="57" fill="url(#hero-app-glow)"/>
              <rect x="11" y="11" width="218" height="218" rx="47" fill="none" stroke="#fff8ec" stroke-opacity=".16" stroke-width="2"/>
              <path d="M72 51h61l38 38v92c0 10-8 18-18 18H72c-10 0-18-8-18-18V69c0-10 8-18 18-18Z" fill="url(#hero-app-paper)"/>
              <path d="M133 51v21c0 9 7 16 16 16h22Z" fill="#e7c5ac"/>
              <rect x="81" y="96" width="62" height="8" rx="4" fill="#a3422a"/>
              <rect x="81" y="116" width="50" height="8" rx="4" fill="#a3422a" fill-opacity=".72"/>
              <rect x="81" y="136" width="34" height="8" rx="4" fill="#a3422a" fill-opacity=".5"/>
              <circle cx="165" cy="163" r="38" fill="url(#hero-app-seal)"/>
              <circle cx="165" cy="163" r="31.5" fill="none" stroke="#fff8ec" stroke-width="2" stroke-opacity=".45"/>
              <path d="m148 163 12 12 23-25" fill="none" stroke="#fff8ec" stroke-width="9" stroke-linecap="round" stroke-linejoin="round"/>
            </svg>
          </div>
          <div class="hero-mark-lockup">
            <strong>审查台</strong>
            <span>需求质量工作台</span>
          </div>
        </aside>
      </div>
      <section class="home-workflow" aria-label="使用流程">
        <div class="home-section-head">
          <div>
            <span class="section-kicker">使用流程</span>
            <h3>三步，把需求变清楚</h3>
          </div>
          <span>从输入到验收，一条线走完</span>
        </div>
        <div class="home-flow">
          <article>
            <span class="flow-number">01</span>
            <h4>放入需求</h4>
            <p>粘贴原文或上传 DOCX / PDF，表格、图片与扫描页一并识别。</p>
          </article>
          <article>
            <span class="flow-number">02</span>
            <h4>读审查报告</h4>
            <p>按风险查看问题，每条都附原文引用与待确认问题。</p>
          </article>
          <article>
            <span class="flow-number">03</span>
            <h4>生成验收标准</h4>
            <p>生成验收标准与测试样例，可编辑后存档。</p>
          </article>
        </div>
        <div class="home-support" aria-label="输入支持">
          <b>输入支持</b>
          <span>DOCX / PDF</span>
          <span>单文件最大 50 MB</span>
          <span>文本最多 10 万字</span>
          <span>图片与表格识别</span>
        </div>
      </section>
    </section>
    <section v-if="page==='review'" class="content review-page">
      <div class="page-intro"><div><h2>输入要审查的需求</h2><p>上传 Word / PDF 或粘贴原文，系统会结合正文与图片信息审查。</p></div></div>
      <div class="workspace-grid"><div class="source-workspace panel"><div class="card-head"><div><h3>来源文档</h3></div><button class="ghost" :disabled="uploading||loading" @click="reset"><RotateCcw :size="14"/>清空</button></div><div class="source-toolbar"><div class="source-title"><FileText :size="16"/><span>{{fileName||'未选择文件'}}</span></div><span class="source-limit">DOCX / PDF · 50 MB</span></div><div v-if="fileName" class="document-file" aria-live="polite"><div class="document-file-icon"><FileText :size="32"/></div><div class="document-file-main"><span class="section-kicker">已解析文件</span><h4>{{fileName}}</h4><p>已提取 {{text.length.toLocaleString()}} 个字符</p><p v-if="documentSource?.visualCount">{{documentSource.visualKind==='page'?'页面视觉识别':'内嵌图片识别'}}：{{documentSource.recognizedVisuals}} / {{documentSource.visualCount}} {{documentSource.visualKind==='page'?'页':'张'}}</p><p v-if="docTokenLine(documentSource)" class="doc-token">{{docTokenLine(documentSource)}}</p><span class="document-ready"><CheckCircle2 :size="14"/>文件已就绪，可开始审查</span></div></div>
        <div v-if="fileName" class="extracted-editor">
          <div class="extracted-head"><span class="section-kicker">可编辑正文</span><span v-if="textEdited" class="edited-chip">正文已手工修改</span><button v-if="textEdited" class="ghost" :disabled="loading" @click="restoreExtracted"><RotateCcw :size="13"/>恢复识别原文</button></div>
          <el-input v-model="text" type="textarea" :rows="10" maxlength="100000" show-word-limit :disabled="loading||uploading" placeholder="识别结果为空或需要补充，可直接在此编辑正文……"/>
          <p class="extracted-hint">可直接修改识别结果，修改后将作为审查依据。</p>
        </div>
      <div v-if="documentSource?.warnings.length" class="document-warnings" role="status"><p v-for="warning in documentSource.warnings" :key="warning"><CircleAlert :size="14"/>{{warning}}</p></div><el-input v-else-if="!fileName" v-model="text" :disabled="uploading||loading" type="textarea" :rows="15" maxlength="100000" show-word-limit placeholder="粘贴需求原文，保留完整上下文和业务约束……"/><div class="upload-zone" :class="{busy:uploading}"><el-upload :auto-upload="false" :show-file-list="false" :disabled="uploading||loading" accept=".docx,.pdf" :on-change="upload"><button class="upload-btn" :disabled="uploading||loading"><Upload :size="15"/>{{uploading?'正在解析与识别…':fileName?'更换文档':'导入 Word / PDF'}}</button></el-upload><div><b>{{uploading?'正在解析文档…':'上传需求文档'}}</b><span>{{uploading?'图片较多时请稍等，勿重复上传':'支持 DOCX / PDF，单个文件不超过 50 MB'}}</span></div><CheckCircle2 v-if="fileName&&!uploading" class="upload-ok" :size="17"/></div></div>
        <aside class="protocol-card">
          <h3>审查设置</h3>
          <p>选择分析视角，开始这次审查。</p>
          <label>分析视角</label>
          <el-select v-model="mode"><el-option label="全面审查" value="全面审查"/><el-option label="重点关注可测试性" value="可测试性"/><el-option label="重点关注安全与权限" value="安全与权限"/></el-select>
          <label class="prompt-label">提示词版本</label>
          <el-select v-model="promptVersion"><el-option label="原提示词" value="original"/><el-option label="修改后提示词" value="revised"/></el-select>
          <button class="run-btn" :disabled="loading||uploading" @click="review"><Play :size="16"/>{{loading?'审查处理中':'开始审查'}}</button>
        </aside></div>
      <div class="method-note panel"><div class="method-icon"><ScanSearch :size="17"/></div><div><b>证据优先</b><span>每条发现都必须附上原文引用。</span></div></div>
    </section>
    <section v-else-if="page==='result'&&current" class="content result-page">
      <div class="result-toolbar"><button class="back-link" @click="page='review'" aria-label="返回需求原文"><ArrowLeft :size="15"/>返回需求原文</button><div class="toolbar-actions"><span class="version-chip">当前 {{currentVersionLabel}} · 共 {{versionTotal}} 个版本</span><button class="outline-btn" :disabled="!!exporting" @click="exportPdf(current.id)"><Download :size="14"/>{{exporting===current.id?'正在导出…':'导出当前版本 PDF'}}</button><button class="outline-btn" @click="editAgain">修改后重审</button></div></div>
      <div v-if="versionTotal > 1" class="version-track panel" aria-label="版本轨迹"><div class="version-track-head"><span class="section-kicker">版本记录</span><span>共 {{versionTotal}} 个版本 · 当前 {{currentVersionLabel}} · 点击历史版本只读回看</span></div><div class="version-track-list"><button v-for="v in versionTrack" :key="v.key" class="version-item" :class="{active:v.active}" @click="openVersion(v.index)"><b>{{v.label}}</b><small>{{v.time}}</small><span v-if="v.index===null" class="version-tag">当前</span></button></div></div>
      <div v-if="readonlyView" class="readonly-banner" role="status"><Ban :size="16"/><div><b>只读：{{shownVersionLabel}} · {{shownVersionTime}}</b><span>回看历史版本：报告数字、发现项与原文引用均为只读，追问已停用。</span></div><button class="outline-btn" @click="backToCurrent"><RotateCcw :size="14"/>返回当前版本</button></div>
      <pre v-if="readonlyView" class="readonly-source panel">{{current.text}}</pre>
      <div v-if="reportOk" class="dashboard-head"><div><h2>需求质量审查报告</h2><p>{{new Date(current.createdAt).toLocaleString('zh-CN')}} · {{ (shownReport.promptLabel||'修改后提示词').replace('Prompt','提示词') }} · {{shownVersionLabel}} · <span :title="shownReport.modelInfo?.reason">{{modelLine}}</span> · <span class="token-cost">{{reportTokenText}}</span></p></div><div class="health-stack"><span v-if="mockOn||ruleOn" class="mock-chip">{{ruleChipText}}</span><div class="health-card" :class="shownReport.riskLevel"><div class="health-label"><Search :size="14"/>总体风险</div><strong>{{riskLabel(shownReport.riskLevel)}}</strong><span>{{shownReport.issues.length}} 个发现项</span></div></div></div>
      <div v-if="!reportOk" class="report-broken panel" role="alert"><CircleAlert :size="20"/><div><b>报告结构异常，已停止渲染</b><p>请返回原文重新审查，或回看其他版本；追问与导出暂时不可用。</p></div></div>
      <div v-if="reportOk&&(mockOn||ruleOn)" class="mock-notice"><Sparkles :size="14"/><span>{{ruleNoticeText}}</span></div>
      <div v-if="reportOk" class="metric-row dashboard-metrics"><div class="metric"><span>高风险</span><strong class="high">{{shownReport.counts.high}}</strong></div><div class="metric"><span>中风险</span><strong class="medium">{{shownReport.counts.medium}}</strong></div><div class="metric"><span>低风险</span><strong class="low">{{shownReport.counts.low}}</strong></div><div class="metric summary-metric"><span>执行摘要</span><strong>{{shownReport.summary}}</strong></div></div>
      <div v-if="reportOk&&shownReport.document" class="report-source panel"><FileText :size="20"/><div><b>{{shownReport.document.fileName}}</b><p v-if="shownReport.document.visualCount">视觉识别：{{shownReport.document.recognizedVisuals}} / {{shownReport.document.visualCount}} {{shownReport.document.visualKind==='page'?'页':'张图片'}}</p><p v-if="docTokenLine(shownReport.document)" class="doc-token">{{docTokenLine(shownReport.document)}}</p><p v-for="warning in shownReport.document.warnings" :key="warning" class="source-warning">{{warning}}</p></div></div><div v-if="reportOk&&shownReport.rag" class="rag-evidence panel"><div><h3>来源片段</h3><p>{{shownReport.ragAnswer}} 方法：{{shownReport.rag.method}}，Top-{{shownReport.rag.topK}}，命中 {{shownReport.rag.resultCount}} 个片段。</p></div><ul><li v-for="chunk in shownReport.rag.chunks" :key="chunk.id"><b>[{{chunk.id}}]</b> {{chunk.source}} / {{chunk.title}} · 得分 {{chunk.score}}</li></ul></div>
      <div v-if="reportOk" class="dashboard-grid"><aside class="findings-panel panel"><div class="findings-head"><div><h3>发现项</h3></div><span class="findings-count">{{shownReport.issues.length}}</span></div><div class="filter-strip"><button :class="{selected:filter==='all'}" @click="filter='all'">全部</button><button v-for="([key,name]) in issueTypes" :key="key" :class="{selected:filter===key}" @click="filter=key">{{name}}</button></div><div class="findings-list" tabindex="0" aria-label="发现项列表"><div v-if="!visibleIssues.length" class="findings-empty"><CheckCircle2 :size="25"/><span>当前筛选没有问题</span></div><button v-for="issue in visibleIssues" :key="issue.id" class="finding-row" :class="{selected:selectedIssue?.id===issue.id}" @click="selectIssue(issue.id)"><span class="finding-severity" :class="issue.severity"></span><span class="finding-copy"><b>{{issue.explanation}}</b><small>{{issue.id}} · {{typeNames[issue.type]||issue.type}}</small></span><ChevronRight :size="15"/></button></div></aside>
        <article v-if="selectedIssue" class="finding-detail panel"><div class="detail-top"><div><span class="issue-id">{{selectedIssue.id}} · {{typeNames[selectedIssue.type]||selectedIssue.type}}</span><h3>{{selectedIssue.explanation}}</h3></div><span class="severity" :class="selectedIssue.severity"><CircleAlert :size="14"/>{{riskLabel(selectedIssue.severity)}}</span></div><div class="quote"><span>原文证据 · {{selectedIssue.location}}</span><p>“{{selectedIssue.quote}}”</p></div><div class="detail-grid"><div v-if="selectedIssue.missingConditions.length"><span class="label">缺失条件</span><ul><li v-for="x in selectedIssue.missingConditions" :key="x">{{x}}</li></ul></div><div v-if="selectedIssue.questions.length"><span class="label">待确认问题</span><ul><li v-for="x in selectedIssue.questions" :key="x">{{x}}</li></ul></div><div v-if="selectedIssue.acceptanceCriteria.length"><span class="label">验收标准</span><ul><li v-for="x in selectedIssue.acceptanceCriteria" :key="x">{{x}}</li></ul></div><div><span class="label">相关角色 / 返工风险</span><p class="roles">{{selectedIssue.relatedRoles.join(' · ')}}</p><p>{{selectedIssue.reworkRisk}}</p></div></div></article><div v-else class="finding-detail panel empty-detail"><CheckCircle2 :size="34"/><h3>暂未发现明显问题</h3><p>{{shownReport.summary}}</p></div></div>
      <div class="follow panel"><div class="follow-copy"><h3>继续追问这份报告</h3><p>每次追问会生成新版本，旧版本自动保留。</p><div class="follow-examples"><span>可以问：</span><button :disabled="readonlyView" @click="question='哪个问题最可能导致返工？'">哪个问题最可能导致返工？</button><button :disabled="readonlyView" @click="question='请把高风险问题改写成验收标准'">改写成验收标准</button><button :disabled="readonlyView" @click="question='还缺少哪些边界条件？'">补充边界条件</button></div><p v-if="readonlyView" class="follow-lock"><Ban :size="13"/>回看历史版本时不能追问，请先返回当前版本</p></div><div class="follow-input"><el-input v-model="question" :disabled="readonlyView||loading" placeholder="输入你想进一步确认的问题……" @keyup.enter="follow"><template #prefix><span class="question-mark">?</span></template></el-input><button class="send-btn" :disabled="loading||readonlyView" @click="follow"><Send :size="15"/>发送</button></div></div>
    </section>
    <section v-else-if="page==='agent'" class="content chat-page agent-page" :class="{ 'is-empty': !agentTurns.length }">
      <div v-if="!agentTurns.length" class="chat-empty">
        <div class="eyebrow">档案分析</div>
        <h2>档案分析助手</h2>
        <p>问风险分布、查看某份档案的全部问题与整改建议，或查知识库里的规则。</p>
      </div>
      <div v-else class="chat-head">
        <div><h2>档案分析助手</h2><span>可直接用编号提问，例如「列出第 2 份档案的全部问题并给建议」</span></div>
        <button class="outline-btn" :disabled="agentLoading" @click="resetAgentChat"><RotateCcw :size="14"/>新对话</button>
      </div>
      <div v-if="agentTurns.length" ref="agentScroll" class="chat-scroll" role="log" aria-live="polite">
        <div v-for="turn in agentTurns" :key="turn.id" class="chat-turn">
          <div class="chat-user"><p>{{ turn.question }}</p></div>
          <div class="chat-assistant">
            <div v-if="turn.loading && !turn.run" class="chat-pending"><RefreshCw :size="15"/>正在分析…</div>
            <template v-else-if="turn.run">
              <div class="chat-assistant-head"><span class="chat-author">分析助手</span><span class="status-chip" :class="turn.run.status">{{ agentStatus(turn.run.status) }}</span></div>
              <p class="agent-text">{{ turn.run.answer }}</p>
              <div v-if="turn.run.confirm" class="agent-confirm"><b>等待确认：{{ turn.run.confirm.tool }}</b><span>{{ turn.run.confirm.impact }}</span></div>
              <details v-if="turn.run.steps?.length" class="agent-trace">
                <summary>工具调用（{{ turn.run.steps.length }}）</summary>
                <ul class="agent-steps"><li v-for="(step,i) in turn.run.steps" :key="i"><b :class="step.status">{{ step.tool }}</b><span>{{ step.resultPreview }}</span><small>{{ step.durationMs }} ms</small></li></ul>
              </details>
              <p v-if="turn.run.modelCalls" class="token-cost-line agent-token-cost">{{ tokenText(turn.run.promptTokens, turn.run.completionTokens, turn.run.totalTokens, turn.run.modelCalls) }}</p>
            </template>
            <p v-else class="chat-failed">这次没有拿到回答，请再试一次。</p>
          </div>
        </div>
      </div>
      <div class="chat-composer">
        <div class="chat-input-box">
          <el-input v-model="agentQuestion" type="textarea" :rows="agentTurns.length ? 2 : 3" resize="none" maxlength="500" show-word-limit :disabled="agentLoading" placeholder="问点什么… 例如：列出第 2 份档案的全部问题与整改建议" @keydown.enter.exact="onAgentEnter"></el-input>
          <button class="chat-send" :disabled="agentLoading || !agentQuestion.trim()" @click="askAgent" :aria-label="agentLoading ? '正在分析' : '发送问题'"><Send :size="15"/><span>{{ agentLoading ? '分析中…' : '发送' }}</span></button>
        </div>
        <div v-if="!agentTurns.length" class="agent-examples">
          <span>试试：</span>
          <button @click="agentQuestion='现在有多少份档案，风险分布如何？'">风险分布</button>
          <button @click="agentQuestion='最近一条档案讲了什么，最严重的问题是什么？'">最近一条档案</button>
          <button @click="agentQuestion='列出最近一份档案的全部问题，并给每个问题一条解决建议'">全部问题与建议</button>
          <button @click="agentQuestion='知识库里文件上传有什么限制？'">知识库</button>
        </div>
        <p v-if="!agentTurns.length" class="chat-hint">也可以直接用编号提问，例如「列出第 2 份档案的全部问题并给建议」</p>
      </div>
    </section>
    <section v-else-if="page==='acceptance'" class="content chat-page acceptance-page" :class="{ 'is-empty': !acRun && !acSelectedReviewId }">
      <div v-if="!acRun && !acSelectedReviewId" class="chat-empty">
        <div class="eyebrow">验收标准</div>
        <h2>把需求变成可验收的测试</h2>
        <p>从档案库选择一份档案，或直接粘贴需求原文，生成带原文引用的验收标准与测试样例。</p>
      </div>
      <div v-else class="chat-head">
        <div>
          <h2>验收标准与测试样例</h2>
          <span v-if="acRun">输入上限 100000 字</span>
          <span v-else-if="acSelectedArchive">档案 #{{ acSelectedArchive.number }} · {{ acSelectedArchive.summary }}</span>
          <span v-else>已选档案</span>
        </div>
        <div class="chat-head-actions">
          <span v-if="acRun" class="status-chip" :class="acRun.status">{{ acStatus(acRun.status) }}</span>
          <button class="outline-btn" :disabled="acLoading || acBusy" @click="acStartOver"><RotateCcw :size="14"/>{{ acRun ? '重新开始' : '更换档案' }}</button>
        </div>
      </div>

      <div v-if="!acRun && !acSelectedReviewId" ref="acScroll" class="chat-scroll acceptance-scroll acceptance-picker-scroll">
        <section class="acceptance-archives panel">
          <div class="acceptance-archives-head">
            <div>
              <span class="section-kicker">从审查档案生成</span>
              <h3>选择档案库中的一份档案</h3>
              <p>点击一份档案，进入它的验收标准工作区：用该档案保存的原文生成验收标准与测试样例，结果可编辑并保存回这份档案。</p>
            </div>
            <span class="archive-note"><History :size="15"/><span>{{ history.length }} 份档案</span></span>
          </div>
          <div v-if="!history.length" class="acceptance-archives-empty">
            <History :size="28"/>
            <p>档案库还没有档案。先完成一次需求审查，再回来选择。</p>
            <button class="run-btn small" @click="page='review'">去新建审查</button>
          </div>
          <div v-else class="acceptance-archive-list">
            <button v-for="item in history" :key="item.id" type="button" class="acceptance-archive-option" :title="item.summary" @click="acChooseArchive(item.id)">
              <span class="archive-number" :aria-label="'档案编号 ' + item.number"><span>编号</span>{{ item.number }}</span>
              <span class="acceptance-archive-copy">
                <b>{{ item.summary }}</b>
                <small>{{ new Date(item.createdAt).toLocaleString('zh-CN') }} · {{ riskLabel(item.riskLevel) }} · 高 {{ item.counts.high || 0 }} / 中 {{ item.counts.medium || 0 }} / 低 {{ item.counts.low || 0 }}</small>
              </span>
              <span class="acceptance-archive-open">选择 <ChevronRight :size="15"/></span>
            </button>
          </div>
        </section>
      </div>

      <div v-else-if="acRun" ref="acScroll" class="chat-scroll acceptance-scroll">
        <article class="acceptance-message panel">
          <p v-if="acRun.error" class="acceptance-error">{{ acRun.error }}</p>
          <AcceptanceResult v-if="acRun.report" :report="acRun.report" :checks="acRun.checks" :meta="acRunMeta"/>
        </article>
      </div>

      <div v-else ref="acScroll" class="chat-scroll acceptance-scroll">
      <section class="acceptance-integration panel">
        <div class="integration-head">
          <div><h3>从所选档案生成验收标准</h3><p>用所选档案保存的原文生成验收标准与测试样例，可编辑后保存回这份档案。</p></div>
          <span class="status-chip" :class="acTask?.status || (acSaved?.saved ? 'SUCCEEDED' : '')">{{acTask?acTask.statusLabel:(acSaved?.saved?'已保存':'未开始')}}</span>
        </div>
        <div class="integration-bar">
          <button class="run-btn integration-run" :disabled="acBusy||acIsActive(acTask)" @click="acGenerate"><Play :size="16"/>{{acIsActive(acTask)?'处理中…':acTask?'重新生成':'生成验收标准'}}</button>
          <button v-if="acIsActive(acTask)" class="ghost" :disabled="acBusy" @click="acCancel"><Ban :size="14"/>取消</button>
          <span class="integration-task">
            <template v-if="acTask">任务 {{acTask.taskId}} · {{acTask.phase}} · {{acElapsed}} 秒<template v-if="acTask.attempts"> · 尝试 {{acTask.attempts}} 次</template></template>
            <template v-else-if="acSelectedArchive">档案 #{{acSelectedArchive.number}} · 生成上限 100000 字</template>
            <template v-else>生成上限 100000 字</template>
          </span>
        </div>
        <p v-if="acTask&&(acTask.promptTokens||acTask.completionTokens)" class="token-cost-line">{{ tokenText(acTask.promptTokens,acTask.completionTokens) }}</p>
        <p v-if="acIsActive(acTask)" class="integration-hint"><RefreshCw :size="13"/>处理中：仅显示阶段和已用时间。</p>
        <p v-if="acTask&&acNextStep" class="integration-hint ac-next-step"><CircleAlert :size="13"/>{{acNextStep}}</p>
        <div v-if="acNotice" class="integration-notice">{{acNotice}}</div>
        <div v-if="acError" class="acceptance-error integration-error">
          <b>{{acError}}</b>
          <div v-if="acTask&&!acIsActive(acTask)" class="error-actions">
            <button v-if="acTask.retryable" class="ghost" @click="acRetry"><RefreshCw :size="13"/>重试</button>
            <button class="ghost" @click="acFallback"><Database :size="13"/>规则流程</button>
            <button class="ghost" @click="acHandoff"><UserCheck :size="13"/>转人工</button>
          </div>
        </div>
        <div v-if="acTask?.degraded" class="degraded-banner"><b>非 AI 结果</b><span>{{acTask.degradeReason||'规则流程生成，字段可能不完整，需要人工补全。'}}</span></div>
        <div v-else-if="acTask?.status==='SUCCEEDED'" class="uncertain-banner"><CircleAlert :size="15"/><span>AI 生成结果，需人工核验：确认每条引用都来自原文、边界条件已覆盖，再保存到档案。</span></div>

        <div v-if="acEditMode&&acDraft" class="acceptance-edit">
          <div class="edit-toolbar"><b>编辑结果（人工核对后保存）</b><div><button class="ghost" @click="acCancelEdit">取消编辑</button><button class="run-btn small" :disabled="acBusy" @click="acSaveEdit"><Save :size="14"/>保存修改</button></div></div>
          <p class="ac-save-hint">“保存修改”只更新本次任务结果，不会写回档案；确认无误后还需点“保存到档案”。</p>
          <label>摘要</label><el-input v-model="acDraft.summary" type="textarea" :rows="2" placeholder="摘要"/>
          <div v-for="(ac,i) in acDraft.acceptanceCriteria" :key="'c'+i" class="edit-grid">
            <div class="edit-card-head"><b>验收标准 {{i+1}}</b><button class="ghost danger" @click="acRemoveCriterion(i)"><Trash2 :size="13"/>删除</button></div>
            <div class="edit-row"><el-input v-model="ac.id" placeholder="编号"/><el-input v-model="ac.title" placeholder="标题"/><el-select v-model="ac.priority"><el-option label="must" value="must"/><el-option label="should" value="should"/><el-option label="could" value="could"/></el-select></div>
            <el-input v-model="ac.given" type="textarea" :rows="1" placeholder="Given"/>
            <el-input v-model="ac.when" type="textarea" :rows="1" placeholder="When"/>
            <el-input v-model="ac.then" type="textarea" :rows="1" placeholder="Then"/>
            <el-input v-model="ac.sourceQuote" placeholder="原文引用（必须逐字来自需求原文）"/>
          </div>
          <button class="ghost" @click="acAddCriterion">添加验收标准</button>
          <div v-for="(ts,i) in acDraft.testSamples" :key="'s'+i" class="edit-grid">
            <div class="edit-card-head"><b>测试样例 {{i+1}}</b><button class="ghost danger" @click="acRemoveSample(i)"><Trash2 :size="13"/>删除</button></div>
            <div class="edit-row"><el-input v-model="ts.id" placeholder="编号"/><el-select v-model="ts.kind"><el-option label="normal" value="normal"/><el-option label="boundary" value="boundary"/><el-option label="exception" value="exception"/></el-select></div>
            <el-input v-model="ts.input" placeholder="输入"/>
            <el-input v-model="ts.expected" placeholder="预期结果"/>
            <el-input v-model="ts.sourceQuote" placeholder="原文引用"/>
          </div>
          <button class="ghost" @click="acAddSample">添加测试样例</button>
          <label>待确认问题（每行一条）</label><el-input v-model="acQuestionsText" type="textarea" :rows="3"/>
          <label>本次限制（每行一条）</label><el-input v-model="acLimitsText" type="textarea" :rows="2"/>
        </div>

        <div v-else-if="acTask?.report" class="integration-result">
          <AcceptanceResult :report="acTask.report" :checks="acTask.checks" :meta="acTaskMeta"/>
        </div>
        <div v-if="acTask&&!acEditMode&&!acIsActive(acTask)" class="integration-actions">
          <button v-if="acTask.actions.includes('edit')" class="ghost" @click="acBeginEdit"><Pencil :size="14"/>编辑</button>
          <button v-if="acTask.actions.includes('apply')" class="run-btn small" :disabled="acBusy||acTask.saved" @click="acApply"><Save :size="14"/>{{acTask.saved?'已保存到档案':'保存到档案'}}</button>
          <button v-if="acTask.actions.includes('retry')" class="ghost" :disabled="acBusy" @click="acRetry"><RefreshCw :size="14"/>重新生成</button>
          <button v-if="acTask.actions.includes('fallback')" class="ghost" :disabled="acBusy" @click="acFallback"><Database :size="14"/>规则流程</button>
          <button v-if="acTask.actions.includes('handoff')" class="ghost" :disabled="acBusy" @click="acHandoff"><UserCheck :size="14"/>转人工</button>
          <button v-if="acTask.actions.includes('discard')" class="ghost danger" :disabled="acBusy" @click="acDiscard"><Ban :size="14"/>放弃结果</button>
        </div>
        <p v-if="acTask&&!acEditMode&&!acIsActive(acTask)&&acTask.report" class="ac-save-hint">“保存到档案”会把当前结果写回审查档案并保留任务快照；“重新生成/规则流程/转人工”会切换为新任务，原任务记录仍保留。</p>
        <p v-if="acTask?.saved" class="saved-note"><CheckCircle2 :size="14"/>已保存到档案：{{acTask.savedAt}}（任务 {{acTask.taskId}}）</p>

        <div v-if="!acTask&&acSaved?.saved&&acSaved.acceptance" class="integration-saved">
          <p class="saved-note"><CheckCircle2 :size="14"/>档案中已保存的验收标准 · {{acSaved.savedAt}} · 任务 {{acSaved.acceptance.taskId}}</p>
          <p v-if="acSaved.acceptance.totalTokens" class="token-cost-line">{{ tokenText(acSaved.acceptance.promptTokens,acSaved.acceptance.completionTokens,acSaved.acceptance.totalTokens,acSaved.acceptance.attempts) }}</p>
          <AcceptanceResult :report="acSaved.acceptance.report" :checks="acSaved.acceptance.checks"/>
        </div>

        <div v-if="acTask&&acTask.sources.length" class="integration-sources">
          <span class="section-kicker">检索来源</span>
          <ul><li v-for="s in acTask.sources" :key="s.id"><b>[{{s.id}}]</b> {{s.source}} / {{s.title}} · 得分 {{s.score}}</li></ul>
          <p>随任务快照保存，便于核对。</p>
        </div>
        <div v-else-if="acTask" class="integration-sources muted">本次任务的来源只有档案原文与逐条引用（未使用检索片段）。</div>

        <div v-if="acTaskList.length>1" class="integration-history">
          <span class="section-kicker">任务记录</span>
          <button v-for="t in acTaskList" :key="t.taskId" class="task-row" :class="{active:t.taskId===acTask?.taskId}" @click="acOpenTask(t)">
            <span class="task-status" :class="t.status">{{t.statusLabel}}</span>
            <span class="task-id">{{t.taskId}}</span>
            <span class="task-meta">{{t.mode}} · {{t.attempts}} 次尝试 · {{Math.round((t.durationMs||0)/1000)}} 秒<template v-if="t.degraded"> · 降级</template><template v-if="t.decision==='DISCARDED'"> · 已放弃</template></span>
          </button>
        </div>
      </section>
      </div>

      <div v-if="!acSelectedReviewId" class="chat-composer">
        <div class="chat-input-box">
          <el-input v-model="acText" type="textarea" :rows="acRun ? 2 : 7" resize="none" maxlength="100000" show-word-limit :disabled="acLoading" placeholder="粘贴需求原文，例如：用户可以上传 DOCX 或 PDF 格式的需求文档，单个文件不超过 50MB……"/>
          <button class="chat-send acceptance-send" :disabled="acLoading || !acText.trim()" @click="generateAcceptance"><Play :size="15"/><span>{{ acLoading ? '生成中…' : '生成验收标准' }}</span></button>
        </div>
        <div class="acceptance-options">
          <span class="acceptance-method"><ScanSearch :size="13"/>自动核对原文约束，必要时修复</span>
          <span class="composer-limit">单次最多 100000 字</span>
          <button v-if="!acRun" class="ghost" :disabled="acLoading" @click="resetAcceptance"><RotateCcw :size="14"/>清空</button>
        </div>
        <div v-if="!acRun" class="agent-examples">
          <span>示例：</span>
          <button v-for="s in acSamples" :key="s.label" @click="acText=s.text">{{ s.label }}</button>
        </div>
      </div>
    </section>
    <section v-else-if="page==='history'" class="content history-page">
      <div class="page-intro">
        <div>
          <h2>审查档案</h2>
          <p>列表最新在前；编号按创建时间从早到晚，最早一份为 1 号，删除后自动重排。可以直接对档案分析助手说「第 2 份档案讲了什么」。</p>
        </div>
        <div class="archive-note"><History :size="16"/><span>{{ history.length }} 份档案</span></div>
      </div>
      <div v-if="!history.length" class="empty panel">
        <History :size="36"/>
        <h3>还没有审查档案</h3>
        <p>完成一次审查后，结果会出现在这里。</p>
        <button class="run-btn small" @click="page='review'">开始第一次审查</button>
      </div>
      <div v-else class="archive-list">
        <article v-for="item in history" :key="item.id" class="archive-row panel">
          <div class="archive-number" :aria-label="'档案编号 ' + item.number"><span>编号</span>{{ item.number }}</div>
          <div class="archive-main">
            <span>{{ new Date(item.createdAt).toLocaleString('zh-CN') }}</span>
            <h3>{{ item.summary }}</h3>
          </div>
          <div class="archive-risk" :class="item.riskLevel">{{ riskLabel(item.riskLevel) }}</div>
          <div class="archive-counts">
            <b class="high" title="高风险">{{ item.counts.high || 0 }}</b>
            <b class="medium" title="中风险">{{ item.counts.medium || 0 }}</b>
            <b class="low" title="低风险">{{ item.counts.low || 0 }}</b>
          </div>
          <button class="icon-btn" :disabled="!!exporting" @click="exportPdf(item.id)" :aria-label="exporting===item.id?'正在导出 PDF':'导出 PDF 报告'" title="导出 PDF 报告"><Download :size="17"/></button>
          <button class="icon-btn" :disabled="loading" @click="openHistory(item.id)" aria-label="查看档案" title="查看档案"><ChevronRight :size="17"/></button>
          <button class="icon-btn" :disabled="loading||acBusy" @click="acceptanceFromHistory(item.id)" aria-label="选择此档案生成验收标准" title="在验收标准页打开此档案"><FileCheck2 :size="16"/></button>
          <button class="icon-btn danger" :disabled="removing===item.id" @click="remove(item.id)" aria-label="删除档案" title="删除档案"><Trash2 :size="16"/></button>
        </article>
      </div>
    </section>
    <el-alert v-if="error" class="error" type="error" :closable="false" show-icon>{{error}}</el-alert>
    <el-dialog v-model="guideOpen" class="guide-dialog" width="min(780px, calc(100vw - 28px))" align-center append-to-body>
      <template #header>
        <div class="guide-heading">
          <span class="section-kicker">快速上手</span>
          <h2>先看这里，再开始审查</h2>
          <p>五个入口，分别解决什么问题、怎么用。</p>
        </div>
      </template>
      <div class="guide-steps">
        <section class="guide-step">
          <span class="guide-step-index">01</span>
          <div><h3>输入需求</h3><p>在「新建审查」粘贴原文，或上传 DOCX / PDF（50 MB 内）。确认识别正文，选好分析视角与提示词版本，点「开始审查」。</p></div>
        </section>
        <section class="guide-step">
          <span class="guide-step-index">02</span>
          <div><h3>读报告</h3><p>左侧是发现项，可按类型筛选；点任意一条，右侧给出原文引用、缺失条件、待确认问题和验收标准。问题多时，在左侧列表内滚动查看。</p></div>
        </section>
        <section class="guide-step">
          <span class="guide-step-index">03</span>
          <div><h3>继续追问</h3><p>在报告下方输入问题，或点示例。每次追问生成一个新版本，旧版本可在「版本记录」中回看。</p></div>
        </section>
        <section class="guide-step">
          <span class="guide-step-index">04</span>
          <div><h3>生成验收标准</h3><p>进入「验收标准」页，在档案库列表中选一份档案，再点「生成验收标准」；核对、编辑后保存回该档案。也可直接粘贴需求原文生成，单次上限 100000 字。</p></div>
        </section>
        <section class="guide-step">
          <span class="guide-step-index">05</span>
          <div><h3>档案与编号</h3><p>「审查档案」列表最新在前；编号按创建时间从早到晚从 1 编号（最早一份为 1 号），删除后自动重排。在「档案分析」可以直接说「第 2 份档案讲了什么」或「删除 3 号档案」，删除前还会再次确认。</p></div>
        </section>
      </div>
      <template #footer>
        <button class="ghost" @click="guideOpen=false">关闭</button>
        <button class="run-btn small" @click="guideOpen=false;page='review'">开始一次审查 <ArrowRight :size="15"/></button>
      </template>
    </el-dialog>
  </main>
</div>
</template>
