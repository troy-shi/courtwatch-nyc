import { defineConfig } from 'vitepress'

const repo = 'https://github.com/troy-shi/courtwatch-nyc'
const live = 'https://77-113-144-116.sslip.io'

export default defineConfig({
  title: 'CourtWatch NYC',
  description: 'User guide for CourtWatch NYC, the online paper sign-up sheet for NYC permit tennis courts.',
  lang: 'en',
  // Served from https://<user>.github.io/courtwatch-nyc/ on GitHub Pages.
  base: '/courtwatch-nyc/',
  cleanUrls: true,
  lastUpdated: false,
  appearance: 'dark',
  head: [['link', { rel: 'icon', href: '/courtwatch-nyc/favicon.svg' }]],
  themeConfig: {
    logo: '/favicon.svg',
    search: { provider: 'local' },
    socialLinks: [{ icon: 'github', link: repo }],
    nav: [
      { text: 'Guide', link: '/guide/start' },
      { text: 'Live site', link: live }
    ],
    sidebar: {
      '/guide/': [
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
    },
    outline: { level: [2, 3], label: 'On this page' }
  }
})
