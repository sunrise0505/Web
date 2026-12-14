<script setup lang="ts">
const members = [
  { name: '郭宗鑫', role: '组长', mark: '郭', work: ['需求梳理、项目初版框架与学校数据库接入', '跨校区预约冲突校验、代码审查、验收与实验报告'] },
  { name: '韩承谕', role: '组员', mark: '韩', work: ['待审核预约过期、时段释放和未签到状态', '工作台查询优化、界面改版与预约交互', '失物招领与体育志愿服务模块开发'] },
  { name: '李宏宇', role: '组员', mark: '李', work: ['场馆收藏、从历史记录再次预约和预约 CSV 导出', '录制项目演示视频'] },
]
const dutyGroups = [
  {
    owner: '郭宗鑫',
    duties: [
      { module: '需求与架构', duty: '需求梳理、项目初版框架、学校数据库接入', output: '需求文档、系统设计' },
      { module: '预约规则', duty: '跨校区时间冲突校验、并发加锁、代码审查', output: '集成测试' },
      { module: '账号安全', duty: '学生注册、邮箱验证码重置密码、管理员临时密码申请', output: '验证码流程' },
      { module: '校园服务', duty: '场馆报修、器材借还、体育活动报名', output: '三个业务模块' },
      { module: '数据统计与监控', duty: '业务统计、可视化图表、系统监控接口', output: '数据统计页' },
      { module: '数据维护', duty: '场馆、场地、器材、活动的删除与恢复', output: '软删除与迁移脚本' },
    ],
  },
  {
    owner: '韩承谕',
    duties: [
      { module: '状态流转', duty: '待审核预约过期、时段释放、未签到状态', output: '预约状态机' },
      { module: '界面与交互', duty: '工作台改版、场馆目录与预约交互', output: '前端页面' },
      { module: '失物招领', duty: '发布寻物和拾获信息、提交线索、核验认领申请', output: '失物登记与认领流程' },
      { module: '体育志愿服务', duty: '发布岗位、设置班次、校验报名冲突、确认服务时长', output: '志愿报名与服务时长记录' },
    ],
  },
  {
    owner: '李宏宇',
    duties: [
      { module: '收藏与导出', duty: '场馆收藏、从历史记录再次预约、预约 CSV 导出', output: '功能与导出' },
    ],
  },
  {
    owner: '郭宗鑫 / 李宏宇',
    duties: [
      { module: '演示与验收', duty: '录制演示视频、手动验收、撰写实验报告', output: '演示视频、实验报告' },
    ],
  },
]
</script>

<template>
  <div class="page-heading team-heading">
    <div><p class="project-course">Web 技术课程 · 第 11 组</p><h1>团队及成员</h1></div>
    <RouterLink to="/project" class="text-link">查看项目展示</RouterLink>
  </div>
  <div class="team-grid">
    <article v-for="member in members" :key="member.name" class="panel team-member">
      <div class="team-member-top">
        <span class="team-mark" aria-hidden="true">{{ member.mark }}</span>
        <div><h2>{{ member.name }}</h2><p>{{ member.role }}</p></div>
      </div>
      <ul><li v-for="work in member.work" :key="work">{{ work }}</li></ul>
    </article>
  </div>
  <section class="team-duty" aria-labelledby="team-duty-title">
    <h2 id="team-duty-title">职责分工</h2>
    <div class="team-duty-scroll">
      <table class="data-table team-duty-table">
        <caption>各功能模块的负责人与主要职责</caption>
        <thead>
          <tr><th scope="col">负责人</th><th scope="col">模块</th><th scope="col">主要职责</th><th scope="col">关键产出</th></tr>
        </thead>
        <tbody v-for="group in dutyGroups" :key="group.owner">
          <tr v-for="(item, index) in group.duties" :key="item.module">
            <th v-if="index === 0" scope="rowgroup" :rowspan="group.duties.length">
              <strong>{{ group.owner }}</strong>
            </th>
            <td>{{ item.module }}</td>
            <td>{{ item.duty }}</td>
            <td>{{ item.output }}</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>
