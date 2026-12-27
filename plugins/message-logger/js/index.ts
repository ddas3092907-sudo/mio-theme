const DEFAULTS = { deletes: true, edits: true, self: true, bots: true, bar: true, color: '#ED4245', opacity: 25, ignored: '', quick: false }
const COLORS = ['#ED4245', '#77A1D9', '#2A9D94', '#D924D5', '#FAA61A', '#3BA55D', '#FFFFFF', '#000000']

let log: any[] = []
let options: any = DEFAULTS
let lastAlert = ''
const history = new Map<string, { name: string, versions: { text: string, time: string }[] }>()
let hide: (entry: any) => void = () => {}

const texts = (node: any, depth = 0): string[] => {
    if (typeof node === 'string') return [node]
    if (!node || typeof node !== 'object' || depth > 6) return []
    if (Array.isArray(node)) return node.flatMap(child => texts(child, depth + 1))
    const props = node.props ?? {}
    return [props.title, props.content, props.text, props.actions, props.children].flatMap(child => texts(child, depth + 1))
}

const confirmPress = (node: any, depth = 0): (() => void) | undefined => {
    if (!node || typeof node !== 'object' || depth > 6) return
    if (Array.isArray(node)) {
        for (const child of node) {
            const found = confirmPress(child, depth + 1)
            if (found) return found
        }
        return
    }
    const props = node.props ?? {}
    if (/^(yes|delete)$/i.test(props.text) && typeof props.onPress === 'function') return props.onPress
    if (typeof props.onConfirm === 'function') return props.onConfirm
    return confirmPress(props.actions, depth + 1) ?? confirmPress(props.children, depth + 1)
}

export default plugin({
    start({ unscoped, cleanup }: any) {
        const { onFluxEventDispatched, Stores } = unscoped.discord.flux
        const { callNativeMethodSync } = unscoped.modules.native
        options = { ...DEFAULTS, ...JSON.parse(callNativeMethodSync('a25.log.get', [])) }

        const { instead } = unscoped.patcher
        const { AlertActionCreators } = unscoped.discord.actions

        hide = entry => {
            Stores.MessageStore._dispatcher.dispatch({ type: 'MESSAGE_DELETE', channelId: entry.channelId, id: entry.id, a25Force: true })
            callNativeMethodSync('a25.log.unmark', [JSON.stringify([entry.id])])
            log = log.filter(other => other.id !== entry.id)
        }

        cleanup(instead(AlertActionCreators, 'openAlert', (args: any[], original: any) => {
            const [key, element] = args
            const words = texts(element).join(' ')
            lastAlert = `${key}: ${words}`.slice(0, 200)
            const press = confirmPress(element)
            if (options.quick && press && /delete message/i.test(words)) return press()
            return original(...args)
        }))

        const skip = (message: any) => {
            const author = message.author ?? {}
            return (options.self && author.id === Stores.UserStore.getCurrentUser()?.id)
                || (options.bots && author.bot)
                || options.ignored.split(/[\s,]+/).includes(author.id)
        }

        const record = (kind: string, message: any, channelId: string) => {
            log = [{ kind, channelId, id: message.id, name: message.author?.username, text: message.content, time: new Date().toLocaleTimeString() }, ...log].slice(0, 300)
        }

        const keep = (channelId: string, id: string) => {
            const message = Stores.MessageStore.getMessage(channelId, id)
            if (!message || skip(message)) return false
            record('deleted', message, channelId)
            callNativeMethodSync('a25.log.mark', [JSON.stringify([id])])
            return true
        }

        cleanup(
            onFluxEventDispatched('MESSAGE_DELETE', (payload: any) => {
                if (payload.a25Force) return payload
                if (options.deletes && keep(payload.channelId, payload.id)) return
                return payload
            }),
            onFluxEventDispatched('MESSAGE_DELETE_BULK', (payload: any) => {
                if (!options.deletes) return payload
                payload.ids = payload.ids.filter((id: string) => !keep(payload.channelId, id))
                return payload
            }),
            onFluxEventDispatched('MESSAGE_UPDATE', (payload: any) => {
                const next = payload.message
                if (!options.edits || typeof next?.content !== 'string') return payload
                const old = Stores.MessageStore.getMessage(next.channel_id, next.id)
                if (!old?.content || old.content === next.content || skip(old)) return payload
                const entry = history.get(next.id) ?? { name: old.author?.username, versions: [{ text: old.content, time: 'original' }] }
                if (entry.versions[entry.versions.length - 1].text === next.content) {
                    payload.message = { ...next, content: old.content }
                    return payload
                }
                entry.versions.push({ text: next.content, time: new Date().toLocaleTimeString() })
                history.delete(next.id)
                history.set(next.id, entry)
                                payload.message = { ...next, content: `${old.content}  \`edited\`\n${next.content}` }
                return payload
            }),
        )
    },

    SettingsComponent({ api }: any) {
        const { React, ReactNative } = api.unscoped.react
        const { callNativeMethodSync } = api.unscoped.modules.native
        const { ScrollView, View, Text, Switch, TextInput, Pressable } = ReactNative
        const h = React.createElement

        const [config, setConfig] = React.useState(() => ({ ...DEFAULTS, ...JSON.parse(callNativeMethodSync('a25.log.get', [])) }))
        const [query, setQuery] = React.useState('')
        const [, refresh] = React.useState(0)

        const update = (patch: object) => {
            options = { ...config, ...patch }
            setConfig(options)
            callNativeMethodSync('a25.log.set', [JSON.stringify(options)])
        }

        const label = (text: string, size = 16) => h(Text, { selectable: true, style: { color: '#D6E3F4', fontSize: size } }, text)
        const button = (text: string, onPress: () => void, color = '#2B374E') =>
            h(Pressable, { key: text, onPress, style: { backgroundColor: color, borderRadius: 12, paddingHorizontal: 14, paddingVertical: 9 } }, label(text))
        const input = (value: string, onChangeText: (value: string) => void, placeholder: string) =>
            h(TextInput, { value, onChangeText, placeholder, placeholderTextColor: '#7F93B5', style: { color: '#D6E3F4', backgroundColor: '#1B2336', borderRadius: 10, padding: 10 } })
        const toggle = (key: string, text: string) =>
            h(View, { style: { flexDirection: 'row', justifyContent: 'space-between' } },
                label(text),
                h(Switch, { value: config[key], onValueChange: (value: boolean) => update({ [key]: value }) }))
        const row = (...children: any[]) => h(View, { style: { flexDirection: 'row', flexWrap: 'wrap', gap: 10, alignItems: 'center' } }, ...children)

        const shown = log.filter(entry => `${entry.name} ${entry.text}`.toLowerCase().includes(query.toLowerCase()))

        return h(ScrollView, { contentContainerStyle: { padding: 16, gap: 16 } },
            toggle('quick', 'Delete my messages without asking'),
            label(`Last popup: ${lastAlert || 'none yet'}`, 12),
            toggle('deletes', 'Keep deleted messages'),
            toggle('edits', 'Show edit history'),
            toggle('self', 'Ignore my own messages'),
            toggle('bots', 'Ignore bots'),
            toggle('bar', 'Side bar on deleted'),
            label('Deleted message color'),
            row(...COLORS.map(color => h(Pressable, {
                key: color,
                onPress: () => update({ color }),
                style: { width: 36, height: 36, borderRadius: 18, backgroundColor: color, borderWidth: config.color === color ? 3 : 1, borderColor: '#9DC1F2' },
            }))),
            input(config.color, color => update({ color }), '#RRGGBB'),
            row(
                button('−', () => update({ opacity: Math.max(0, config.opacity - 5) })),
                button('+', () => update({ opacity: Math.min(100, config.opacity + 5) })),
                label(`Tint strength: ${config.opacity}%`)),
            input(config.ignored, ignored => update({ ignored }), 'ignored user IDs'),
            row(
                button('Refresh log', () => refresh((n: number) => n + 1)),
                button('Hide all deleted', () => { log.filter(entry => entry.kind === 'deleted').forEach(hide); refresh((n: number) => n + 1) }),
                button('Clear log', () => { log = []; history.clear(); callNativeMethodSync('a25.log.clear', []); refresh((n: number) => n + 1) }, '#8B2E3A')),
            input(query, setQuery, 'search the log'),
            label('Edit history'),
            ...[...history.entries()].reverse()
                .filter(([, entry]) => `${entry.name} ${entry.versions.map(v => v.text).join(' ')}`.toLowerCase().includes(query.toLowerCase()))
                .map(([id, entry]) => h(View, { key: id, style: { backgroundColor: '#1B2336', borderRadius: 10, padding: 10, gap: 6 } },
                    label(`${entry.name} · edited ${entry.versions.length - 1}×`, 12),
                    ...entry.versions.map((version, n) => h(View, { key: n },
                        label(`${n + 1}. ${n === entry.versions.length - 1 ? 'now' : version.time}`, 12),
                        label(version.text))))),
            label('Deleted messages'),
            ...shown.map((entry, i) => h(View, { key: i, style: { backgroundColor: '#1B2336', borderRadius: 10, padding: 10 } },
                label(`${entry.name} · ${entry.kind} · ${entry.time}`, 12),
                label(entry.text || '(attachment)'),
                entry.kind === 'deleted' ? button('Hide from chat', () => { hide(entry); refresh((n: number) => n + 1) }) : null)))
    },
})
