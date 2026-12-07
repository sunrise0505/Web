<script setup lang="ts">
const members = [
  { name: '郭宗鑫', role: '组长', mark: '郭', work: ['需求梳理、项目初版框架与学校数据库接入', '跨校区预约冲突校验、代码审查、验收与实验报告'] },
  { name: '韩承谕', role: '组员', mark: '韩', work: ['待审核预约过期、时段释放和未签到状态', '工作台查询优化、界面改版与预约交互'] },
  { name: '李宏宇', role: '组员', mark: '李', work: ['场馆收藏、从历史记录再次预约和预约 CSV 导出', '录制项目演示视频'] },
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
</template>
