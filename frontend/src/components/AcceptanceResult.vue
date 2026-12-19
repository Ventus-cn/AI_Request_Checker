<script setup lang="ts">
type Criterion={id:string;title:string;given:string;when:string;then:string;sourceQuote:string;priority:string}
type TestSample={id:string;kind:string;input:string;expected:string;sourceQuote:string}
type Report={summary:string;requirementKind?:string;acceptanceCriteria:Criterion[];testSamples:TestSample[];openQuestions:string[];limits?:string[]}
type ConstraintCheck={token:string;clause:string;covered:boolean;coveredBy?:string|null}
type Checks={schemaOk:boolean;groundingOk:boolean;structureOk:boolean;coverageOk:boolean;messages:string[];constraints?:ConstraintCheck[];features?:ConstraintCheck[]}
const props=defineProps<{report:Report;checks?:Checks;meta?:string[]}>()
const kind=(k?:string)=>k==='insufficient'?'信息不足':k==='out_of_scope'?'超出范围':k==='normal'?'正常需求':'未标注'
const testKind=(k:string)=>k==='normal'?'正常':k==='boundary'?'边界':'异常'
const coveredCount=(list?:ConstraintCheck[])=>list?list.filter(c=>c.covered).length:0
</script>

<template>
  <div class="acceptance-body">
    <p class="acceptance-summary">{{props.report.summary}}</p>
    <div class="acceptance-meta">
      <span>类型：{{kind(props.report.requirementKind)}}</span>
      <span>验收标准 {{props.report.acceptanceCriteria?.length||0}} 条</span>
      <span>测试样例 {{props.report.testSamples?.length||0}} 条</span>
      <span v-for="m in props.meta||[]" :key="m">{{m}}</span>
    </div>
    <div v-if="props.checks" class="acceptance-checks">
      <div :class="{pass:props.checks.schemaOk}" title="字段是否齐全、编号是否重复"><b>结构</b><span>{{props.checks.schemaOk?'通过':'未通过'}}</span></div>
      <div :class="{pass:props.checks.groundingOk}" title="每条引用能否在原文中逐字找到"><b>引用</b><span>{{props.checks.groundingOk?'可核验':'不可核验'}}</span></div>
      <div :class="{pass:props.checks.structureOk}" title="每条验收标准是否都有 Given / When / Then"><b>Given/When/Then</b><span>{{props.checks.structureOk?'完整':'有缺项'}}</span></div>
      <div :class="{pass:props.checks.coverageOk}" title="是否覆盖正常/边界/异常样例及来源数值约束"><b>覆盖</b><span>{{props.checks.coverageOk?'正常/边界/异常':'不完整'}}</span></div>
    </div>
    <p v-if="props.checks&&props.checks.messages.length" class="check-messages">{{props.checks.messages.join('；')}}</p>
    <p v-if="props.checks" class="checks-legend">检查含义：结构=字段齐全且编号不重复；引用=能在原文中逐字核验；Given/When/Then=前置条件/操作/预期结果；覆盖=正常/边界/异常样例与来源约束。</p>
    <div v-if="props.checks?.constraints?.length" class="constraint-box">
      <div class="constraint-head"><b>来源约束清单</b><span>{{coveredCount(props.checks.constraints)}} / {{props.checks.constraints.length}} 已覆盖</span></div>
      <ul>
        <li v-for="c in props.checks.constraints" :key="c.token" :class="{miss:!c.covered}">
          <b class="c-token">{{c.token}}</b>
          <span class="c-clause">{{c.clause}}</span>
          <small class="c-by">{{c.covered?(c.coveredBy?'覆盖于 '+c.coveredBy:'已覆盖'):'未覆盖'}}</small>
        </li>
      </ul>
      <p class="constraint-note">按来源句核验：数字与单位必须出现在同一条验收标准或同一条测试样例 expected 中，并保留原有条件/否定表达。</p>
    </div>
    <div v-if="props.checks?.features?.length" class="constraint-box feature-box">
      <div class="constraint-head"><b>关键功能约束清单</b><span>{{coveredCount(props.checks.features)}} / {{props.checks.features.length}} 已覆盖</span></div>
      <ul>
        <li v-for="c in props.checks.features" :key="'f-'+c.clause" :class="{miss:!c.covered}">
          <b class="c-token">{{c.token}}</b>
          <span class="c-clause">{{c.clause}}</span>
          <small class="c-by">{{c.covered?(c.coveredBy?'覆盖于 '+c.coveredBy:'已覆盖'):'未覆盖'}}</small>
        </li>
      </ul>
      <p class="constraint-note">按来源句核验：权限、删除/注销、角色限定、通知/导出/关闭等整项功能要出现在同一条验收标准或测试样例 expected 中，不能只写在待确认问题里。</p>
    </div>
    <div v-if="props.report.acceptanceCriteria?.length" class="acceptance-list">
      <article v-for="ac in props.report.acceptanceCriteria" :key="ac.id" class="ac-card">
        <div class="ac-head"><b>{{ac.id}} · {{ac.title}}</b><span class="ac-priority" :class="ac.priority">{{ac.priority}}</span></div>
        <p class="ac-gwt"><span>Given</span>{{ac.given}}</p>
        <p class="ac-gwt"><span>When</span>{{ac.when}}</p>
        <p class="ac-gwt"><span>Then</span>{{ac.then}}</p>
        <p class="ac-quote" :class="{unverified:props.checks&&!props.checks.groundingOk}">“{{ac.sourceQuote}}”</p>
      </article>
    </div>
    <div v-if="props.report.testSamples?.length" class="acceptance-tests">
      <h4>测试样例</h4>
      <article v-for="ts in props.report.testSamples" :key="ts.id" class="ts-row">
        <span class="kind-badge" :class="ts.kind">{{testKind(ts.kind)}}</span>
        <div><b>{{ts.id}}</b><p>{{ts.input}} → {{ts.expected}}</p></div>
      </article>
    </div>
    <div v-if="props.report.openQuestions?.length" class="acceptance-questions">
      <h4>待确认问题</h4>
      <ul><li v-for="(q,i) in props.report.openQuestions" :key="i">{{q}}</li></ul>
    </div>
    <div v-if="props.report.limits?.length" class="acceptance-questions">
      <h4>本次限制</h4>
      <ul><li v-for="(q,i) in props.report.limits" :key="i">{{q}}</li></ul>
    </div>
  </div>
</template>
