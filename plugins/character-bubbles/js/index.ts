const DEFAULTS = { enabled: true, glass: true, border: true, gradient: true, auto: true, color: '#1B2336', opacity: 70, corner: 16, avatar: 30, people: {} }

const PALETTE = [
    ['Mio', '#4E6C9E'], ['Miku', '#2A9D94'], ['Teto', '#C62848'], ['Sakura', '#D9739F'],
    ['Violet', '#7A4FC4'], ['Gold', '#B8892E'], ['Forest', '#3F8A55'], ['Night', '#1B2336'],
]

export default plugin({
    SettingsComponent({ api }: any) {
        const { React, ReactNative } = api.unscoped.react
        const { callNativeMethodSync } = api.unscoped.modules.native
        const { ScrollView, View, Text, Switch, TextInput, Pressable } = ReactNative
        const h = React.createElement

        const read = (name: string) => JSON.parse(callNativeMethodSync(name, []))
        const [config, setConfig] = React.useState(() => ({ ...DEFAULTS, ...read('a25.char.get') }))
        const [seen] = React.useState(() => read('a25.char.seen'))
        const [id, setId] = React.useState('')
        const [backup, setBackup] = React.useState('')

        const save = (next: any) => {
            setConfig(next)
            callNativeMethodSync('a25.char.set', [JSON.stringify(next)])
        }
        const update = (patch: object) => save({ ...config, ...patch })

        const label = (text: string) => h(Text, { style: { color: '#D6E3F4', fontSize: 16 } }, text)
        const row = (...children: any[]) =>
            h(View, { style: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 10 } }, ...children)
        const button = (text: string, onPress: () => void, color = '#2B374E') =>
            h(Pressable, { key: text, onPress, style: { backgroundColor: color, borderRadius: 12, paddingHorizontal: 14, paddingVertical: 9 } }, label(text))
        const input = (value: string, onChangeText: (value: string) => void, placeholder: string) =>
            h(TextInput, { value, onChangeText, placeholder, placeholderTextColor: '#7F93B5', style: { color: '#D6E3F4', backgroundColor: '#1B2336', borderRadius: 10, padding: 10 } })

        const toggle = (key: string, text: string) =>
            h(View, { style: { flexDirection: 'row', justifyContent: 'space-between' } },
                label(text),
                h(Switch, { value: config[key], onValueChange: (value: boolean) => update({ [key]: value }) }))

        const stepper = (key: string, text: string, step: number, max: number) =>
            row(
                button('−', () => update({ [key]: Math.max(0, config[key] - step) })),
                button('+', () => update({ [key]: Math.min(max, config[key] + step) })),
                label(`${text}: ${config[key]}`))

        const assign = (color: string) =>
            id ? update({ people: { ...config.people, [id]: color } }) : update({ color })

        const remove = () => {
            const people = { ...config.people }
            delete people[id]
            update({ people })
        }

        return h(ScrollView, { contentContainerStyle: { padding: 16, gap: 18 } },
            toggle('enabled', 'Character bubbles'),
            toggle('auto', 'Auto color for everyone'),
            toggle('glass', 'Glass shine'),
            toggle('gradient', 'Gradient'),
            toggle('border', 'Glowing border'),
            label('1. Pick a person (open a chat first)'),
            row(...Object.entries(seen).map(([key, name]) =>
                button(String(name), () => setId(key), key === id ? '#4E7CC4' : config.people[key] ?? '#2B374E'))),
            input(id, setId, 'or paste a user ID (empty = default color)'),
            label('2. Pick a color'),
            row(...PALETTE.map(([name, color]) => button(name, () => assign(color), color))),
            input((id ? config.people[id] : config.color) ?? '', assign, 'custom #RRGGBB'),
            id ? button('Reset this person', remove) : null,
            stepper('opacity', 'Opacity %', 10, 100),
            stepper('corner', 'Bubble roundness', 2, 30),
            stepper('avatar', 'Avatar roundness', 5, 50),
            label('Backup: copy or paste your setup'),
            input(backup, setBackup, 'paste backup here'),
            row(
                button('Show my setup', () => setBackup(JSON.stringify(config))),
                button('Load it', () => {
                    try { save({ ...DEFAULTS, ...JSON.parse(backup) }) } catch {}
                })),
            label('Restart the app to apply changes.'))
    },
})
