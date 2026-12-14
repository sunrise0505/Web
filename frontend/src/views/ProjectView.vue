<script setup lang="ts">
import { ArrowRight, CalendarDays, ChartColumn, ClipboardCheck, MapPin, Search, HandHeart, Package, Wrench, Trophy } from 'lucide-vue-next'
import { user } from '../state'

const modules = [
  { name: '找场与预约', detail: '按校区和运动类型筛选场馆。羽毛球和篮球可查看各时段剩余场地数，按编号选场。', icon: MapPin },
  { name: '审核与签到', detail: '管理员处理申请，学生本人在规定时间内签到。预约记录可查看每一步的办理人。', icon: ClipboardCheck },
  { name: '时段管理', detail: '系统校验场地占用和个人时间冲突。待审核申请过期后，剩余时段恢复开放。', icon: CalendarDays },
  { name: '场馆报修', detail: '学生提交设施问题，管理员受理并填写处理结果。', icon: Wrench },
  { name: '器材借还', detail: '提交器材借用单，管理员确认发放及归还，库存随操作更新。', icon: Package },
  { name: '体育活动报名', detail: '查看校内活动、报名和查询名额，管理员可查看报名名单。', icon: Trophy },
  { name: '失物招领', detail: '按校区和场馆查找失物，发布寻物或拾获信息，提交线索并核验认领申请。', icon: Search },
  { name: '体育志愿服务', detail: '管理员发布岗位与班次，学生报名参加，服务结束后由管理员确认实际时长。', icon: HandHeart },
  { name: '数据统计', detail: '查看预约趋势、场馆评分排行、报修类别、器材使用率和活动报名情况。', icon: ChartColumn },
]
</script>

<template>
  <section class="project-showcase">
    <div class="project-copy">
      <p class="project-course">Web 技术课程 · 第 11 组</p>
      <h1>山东大学<br />校园体育服务平台</h1>
      <p>预约场馆、报修设施、借还器材、报名体育活动、查找失物和参加志愿服务。</p>
      <div class="project-links">
        <RouterLink class="button primary" :to="user ? '/' : '/login'">进入系统 <ArrowRight :size="17" /></RouterLink>
        <RouterLink class="button secondary" to="/team">团队成员</RouterLink>
      </div>
    </div>
    <figure class="project-preview">
      <img src="/project-dashboard.jpg" width="1280" height="645" alt="学生工作台，展示下一场预约和最近预约记录" />
      <figcaption>学生工作台</figcaption>
    </figure>
  </section>
  <section class="project-section" aria-labelledby="project-modules">
    <h2 id="project-modules">系统功能</h2>
    <div class="project-module-grid">
      <article v-for="module in modules" :key="module.name" class="panel project-module">
        <component :is="module.icon" :size="23" aria-hidden="true" />
        <h3>{{ module.name }}</h3>
        <p>{{ module.detail }}</p>
      </article>
    </div>
  </section>
  <section class="panel project-data" aria-labelledby="project-data-title">
    <h2 id="project-data-title">业务数据关系</h2>
    <ul>
      <li><strong>用户、场馆与预约</strong> 每个场馆可设多块场地。新预约关联申请人、场馆和具体场地，同一时段可由不同学生分场预约。</li>
      <li><strong>预约与操作记录</strong> 每条操作记录关联一笔预约和一位办理人。打开预约记录可查看提交、审核、取消和签到的时间线。</li>
      <li><strong>报修与办理人</strong> 工单关联场馆、报修人和管理员，保留办理结果。</li>
      <li><strong>借用单与器材</strong> 一张借用单可包含多条器材明细，发放和归还同时调整库存。</li>
      <li><strong>活动与报名</strong> 每个报名关联一个活动和一名学生，并按活动名额校验。</li>
      <li><strong>失物与认领</strong> 每条失物信息关联场馆和发布者，申请人提交的核验说明仅对相关账号可见。</li>
      <li><strong>岗位与班次</strong> 一个志愿岗位可设置多个班次，报名记录关联学生、班次、确认人和实际服务时长。</li>
    </ul>
  </section>
</template>
