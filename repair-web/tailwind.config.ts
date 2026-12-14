import type { Config } from 'tailwindcss'

/**
 * Tailwind 映射：只消费 tokens.css 中的语义 Token，不重复定义色值。
 * Token 唯一来源：.BearWhite/sdlc-workflow/ui/design.md v1.0
 */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{vue,ts,tsx}'],
  theme: {
    extend: {
      colors: {
        primary: {
          DEFAULT: 'var(--bx-color-primary)',
          hover: 'var(--bx-color-primary-hover)',
          active: 'var(--bx-color-primary-active)',
          subtle: 'var(--bx-color-primary-subtle)',
          on: 'var(--bx-color-on-primary)',
        },
        secondary: 'var(--bx-color-secondary)',
        link: 'var(--bx-color-link)',
        page: 'var(--bx-color-bg)',
        surface: {
          DEFAULT: 'var(--bx-color-surface)',
          header: 'var(--bx-color-surface-header)',
          sidebar: 'var(--bx-color-surface-sidebar)',
          sunken: 'var(--bx-color-surface-sunken)',
          popover: 'var(--bx-color-popover)',
        },
        input: 'var(--bx-color-input-bg)',
        ink: {
          DEFAULT: 'var(--bx-text-primary)',
          secondary: 'var(--bx-text-secondary)',
          caption: 'var(--bx-text-caption)',
          disabled: 'var(--bx-text-disabled)',
          inverse: 'var(--bx-text-inverse)',
        },
        line: {
          DEFAULT: 'var(--bx-border-default)',
          strong: 'var(--bx-border-strong)',
          divider: 'var(--bx-border-divider)',
          focus: 'var(--bx-border-focus)',
          danger: 'var(--bx-border-danger)',
        },
        success: {
          DEFAULT: 'var(--bx-color-success)',
          fg: 'var(--bx-color-success-fg)',
          bg: 'var(--bx-color-success-bg)',
        },
        warning: {
          DEFAULT: 'var(--bx-color-warning)',
          fg: 'var(--bx-color-warning-fg)',
          bg: 'var(--bx-color-warning-bg)',
        },
        danger: {
          DEFAULT: 'var(--bx-color-danger)',
          fg: 'var(--bx-color-danger-fg)',
          bg: 'var(--bx-color-danger-bg)',
        },
        info: {
          DEFAULT: 'var(--bx-color-info)',
          fg: 'var(--bx-color-info-fg)',
          bg: 'var(--bx-color-info-bg)',
        },
        neutral: {
          fg: 'var(--bx-color-neutral-fg)',
          bg: 'var(--bx-color-neutral-bg)',
        },
      },
      fontFamily: {
        sans: [
          '"Noto Sans SC"',
          '"PingFang SC"',
          '"Microsoft YaHei"',
          '"Segoe UI"',
          'system-ui',
          'sans-serif',
        ],
        mono: ['"Fira Code"', '"Cascadia Code"', 'Consolas', 'monospace'],
      },
      fontSize: {
        caption: ['var(--bx-text-12)', { lineHeight: '18px' }],
        'body-sm': ['var(--bx-text-13)', { lineHeight: '20px' }],
        body: ['var(--bx-text-14)', { lineHeight: '21px' }],
        'title-sm': ['var(--bx-text-16)', { lineHeight: '24px' }],
        title: ['var(--bx-text-18)', { lineHeight: '26px' }],
        'page-title': ['var(--bx-text-20)', { lineHeight: '28px' }],
        display: ['var(--bx-text-24)', { lineHeight: '32px' }],
        metric: ['var(--bx-text-28)', { lineHeight: '36px' }],
        'metric-lg': ['var(--bx-text-32)', { lineHeight: '40px' }],
      },
      spacing: {
        page: 'var(--bx-page-padding)',
        card: 'var(--bx-card-padding)',
        'card-gap': 'var(--bx-card-gap)',
        'kpi-gap': 'var(--bx-kpi-gap)',
        'cell-x': 'var(--bx-table-cell-x)',
        'cell-y': 'var(--bx-table-cell-y)',
        header: 'var(--bx-header-height)',
        sidebar: 'var(--bx-sidebar-width)',
      },
      borderRadius: {
        sm: 'var(--bx-radius-sm)',
        md: 'var(--bx-radius-md)',
        lg: 'var(--bx-radius-lg)',
        xl: 'var(--bx-radius-xl)',
        pill: 'var(--bx-radius-pill)',
      },
      boxShadow: {
        card: 'var(--bx-shadow-sm)',
        popover: 'var(--bx-shadow-md)',
        modal: 'var(--bx-shadow-lg)',
        focus: 'var(--bx-shadow-focus)',
      },
      zIndex: {
        sticky: 'var(--bx-z-sticky)',
        dropdown: 'var(--bx-z-dropdown)',
        overlay: 'var(--bx-z-overlay)',
        modal: 'var(--bx-z-modal)',
        toast: 'var(--bx-z-toast)',
        tooltip: 'var(--bx-z-tooltip)',
      },
      transitionDuration: {
        fast: 'var(--bx-duration-fast)',
        base: 'var(--bx-duration-base)',
        medium: 'var(--bx-duration-medium)',
        slow: 'var(--bx-duration-slow)',
      },
    },
  },
  plugins: [],
} satisfies Config