import { defineConfig } from 'vitepress'

const repo = 'https://github.com/troy-shi/courtwatch-nyc'
const live = 'https://77-113-144-116.sslip.io'

const enSidebar = [
  {
    text: 'Guide',
    items: [
      { text: 'Getting started', link: '/guide/start' },
      { text: 'Player guide', link: '/guide/player' },
      { text: 'Admin guide', link: '/guide/admin' },
      { text: 'Quick test', link: '/guide/quick-test' },
      { text: 'Questions', link: '/guide/faq' }
    ]
  }
]

const zhSidebar = [
  {
    text: '使用指南',
    items: [
      { text: '开始使用', link: '/zh/guide/start' },
      { text: '球员指南', link: '/zh/guide/player' },
      { text: '管理员指南', link: '/zh/guide/admin' },
      { text: '快速测试', link: '/zh/guide/quick-test' },
      { text: '常见问题', link: '/zh/guide/faq' }
    ]
  }
]

export default defineConfig({
  title: 'CourtWatch NYC',
  description: 'User guide for CourtWatch NYC, the online paper sign-up sheet for NYC permit tennis courts.',
  // Served from https://<user>.github.io/courtwatch-nyc/ on GitHub Pages.
  base: '/courtwatch-nyc/',
  cleanUrls: true,
  lastUpdated: false,
  appearance: 'dark',
  head: [['link', { rel: 'icon', href: '/courtwatch-nyc/favicon.svg' }]],
  themeConfig: {
    logo: '/favicon.svg',
    search: { provider: 'local' },
    socialLinks: [{ icon: 'github', link: repo }]
  },
  locales: {
    root: {
      label: 'English',
      lang: 'en',
      themeConfig: {
        nav: [
          { text: 'Guide', link: '/guide/start' },
          { text: 'Live site', link: live }
        ],
        sidebar: { '/guide/': enSidebar },
        outline: { level: [2, 3], label: 'On this page' }
      }
    },
    zh: {
      label: '中文',
      lang: 'zh-CN',
      link: '/zh/',
      themeConfig: {
        nav: [
          { text: '使用指南', link: '/zh/guide/start' },
          { text: '线上网站', link: live }
        ],
        sidebar: { '/zh/guide/': zhSidebar },
        outline: { level: [2, 3], label: '本页内容' },
        docFooter: { prev: '上一页', next: '下一页' },
        darkModeSwitchLabel: '外观',
        sidebarMenuLabel: '目录',
        returnToTopLabel: '回到顶部',
        langMenuLabel: '语言'
      }
    }
  }
})
