/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        ink: {
          950: '#08080A',
          900: '#0B0B0E',
          850: '#0F0F13',
          800: '#131318',
          700: '#1A1A21',
          600: '#23232B',
          500: '#2E2E38',
        },
        line: '#26262E',
        mist: '#9A9AA3',
        paper: '#F3F1EC',
        ember: {
          DEFAULT: '#FF5C1A',
          400: '#FF7A3D',
          600: '#E04A0F',
          900: '#3A1608',
        },
      },
      fontFamily: {
        sans: ['Inter', 'ui-sans-serif', 'system-ui', '-apple-system', 'Segoe UI', 'sans-serif'],
        display: ['Iowan Old Style', 'Palatino', 'Palatino Linotype', 'Georgia', 'serif'],
        mono: ['JetBrains Mono', 'SFMono-Regular', 'Menlo', 'Consolas', 'monospace'],
      },
      boxShadow: {
        glow: '0 0 0 1px rgba(255, 92, 26, 0.24), 0 24px 60px -32px rgba(255, 92, 26, 0.55)',
        panel: '0 24px 80px -48px rgba(0, 0, 0, 0.9)',
      },
      borderRadius: {
        xl2: '1.25rem',
      },
      keyframes: {
        rise: {
          '0%': { opacity: '0', transform: 'translateY(6px)' },
          '100%': { opacity: '1', transform: 'translateY(0)' },
        },
      },
      animation: {
        rise: 'rise 220ms ease-out both',
      },
    },
  },
  plugins: [],
}
