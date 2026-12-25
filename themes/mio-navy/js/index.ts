/// <reference types="@valenced/themes-api" />

// Darkest to lightest: brightness (0-1) and the navy shade used for it
const ramp: [number, number[]][] = [
  [0, [7, 10, 18]], [0.12, [15, 21, 34]], [0.2, [27, 35, 54]],
  [0.35, [43, 55, 78]], [0.6, [137, 175, 220]], [0.8, [214, 227, 244]], [1, [255, 255, 255]],
]

const hex = (n: number) => Math.round(n).toString(16).padStart(2, '0')

// Recolors a Discord grey to the navy shade of the same brightness, keeping its alpha
function tint(color: string) {
  const [r, g, b] = [1, 3, 5].map(i => parseInt(color.slice(i, i + 2), 16))
  const l = (0.299 * r + 0.587 * g + 0.114 * b) / 255
  const i = Math.max(1, ramp.findIndex(([stop]) => stop >= l))
  const [a, from] = ramp[i - 1]
  const [z, to] = ramp[i]
  const t = (l - a) / (z - a)
  return '#' + from.map((v, k) => hex(v + (to[k] - v) * t)).join('') + color.slice(7)
}

const semantic = {
  BACKGROUND_BASE_LOWEST: '#0A0E18',
  BACKGROUND_BASE_LOWER: '#0F1522',
  BACKGROUND_BASE_LOW: '#0F1522',
  BACKGROUND_SURFACE_HIGH: '#1B2336',
  BACKGROUND_SURFACE_HIGHER: '#1B2336',
  BACKGROUND_SURFACE_HIGHEST: '#1B2336',
  TEXT_DEFAULT: '#D6E3F4',
  TEXT_MUTED: '#A9C3E6',
  TEXT_LINK: '#9DC1F2',
  BRAND_500: '#77A1D9',
  BADGE_NOTIFICATION_BACKGROUND: '#4E7CC4',
  STATUS_DANGER: '#4E7CC4',
  BACKGROUND_MENTIONED: '#77A1D940',
  BACKGROUND_MENTIONED_HOVER: '#77A1D955',
  BACKGROUND_MESSAGE_HIGHLIGHT: '#77A1D940',
  MESSAGE_MENTIONED_BACKGROUND_DEFAULT: '#77A1D940',
  MESSAGE_MENTIONED_BACKGROUND_HOVER: '#77A1D955',
  MESSAGE_HIGHLIGHT_BACKGROUND_DEFAULT: '#77A1D940',
}

export default plugin({
  preInit({ themes }) {
    themes.registerGroup('a25', { name: 'A25' })
    themes.registerTheme('a25', 'mio-navy', {
      name: 'Mio Navy',
      getColors: discord => ({
        semantic: { dark: semantic, darker: semantic, midnight: semantic },
        raw: Object.fromEntries(
          Object.entries(discord.raw)
            .filter(([k, v]) => /NEUTRAL_|PRIMARY_|PLUM_|YELLOW|RED_/.test(k) && v.startsWith('#'))
            // Yellow (mention line) and red (ping badges) become blue
            .map(([k, v]) => [k, /YELLOW|RED_/.test(k) ? '#77A1D9' + v.slice(7) : tint(v)]),
        ),
      }),
      background: {
        path: 'https://raw.githubusercontent.com/ddas3092907-sudo/Emma.json/main/3504-Picsart-AiImageEnhancer.jpg',
        dimming: 0.42,
      },
    })
  },
})

