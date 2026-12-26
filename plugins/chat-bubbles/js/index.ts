const DEFAULTS = { enabled: true, glass: true, color: '#1B2336', opacity: 70, corner: 16, avatar: 30 }

const COLORS = ['#1B2336', '#0F1522', '#77A1D9', '#FFFFFF', '#000000', '#2A9D94', '#C62828', '#D924D5']

export default plugin({
    SettingsComponent({ api }: any) {
        const { React, ReactNative } = api.unscoped.react
        const { callNativeMethodSync } = api.unscoped.modules.native
        const { ScrollView, View, Text, Switch, TextInput, Pressable } = ReactNative
        const h = React.createElement

        const [config, setConfig] = React.useState(() => ({
            ...DEFAULTS,
            ...JSON.parse(callNativeMethodSync('a25.bubbles.get', [])),
        }))

        const update = (patch: object) => {
            const next = { ...config, ...patch }
            setConfig(next)
            callNativeMethodSync('a25.bubbles.set', [JSON.stringify(next)])
        }

        const label = (text: string) => h(Text, { style: { color: '#D6E3F4', fontSize: 16 } }, text)

        const toggle = (key: string, text: string) =>
            h(View, { style: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' } },
                label(text),
                h(Switch, { value: config[key], onValueChange: (value: boolean) => update({ [key]: value }) }))

        const stepper = (key: string, text: string, step: number, max: number) => {
            const button = (sign: string, delta: number) =>
                h(Pressable, {
                    onPress: () => update({ [key]: Math.min(max, Math.max(0, config[key] + delta)) }),
                    style: { paddingHorizontal: 18, paddingVertical: 8, backgroundColor: '#2B374E', borderRadius: 10 },
                }, label(sign))
            return h(View, { style: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' } },
                label(`${text}: ${config[key]}`),
                h(View, { style: { flexDirection: 'row', gap: 8 } }, button('−', -step), button('+', step)))
        }

        return h(ScrollView, { contentContainerStyle: { padding: 16, gap: 20 } },
            toggle('enabled', 'Chat bubbles'),
            toggle('glass', 'Liquid glass'),
            label('Bubble color'),
            h(View, { style: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 } },
                ...COLORS.map(color => h(Pressable, {
                    key: color,
                    onPress: () => update({ color }),
                    style: {
                        width: 36, height: 36, borderRadius: 18, backgroundColor: color,
                        borderWidth: config.color === color ? 3 : 1, borderColor: '#9DC1F2',
                    },
                }))),
            h(TextInput, {
                value: config.color,
                onChangeText: (color: string) => update({ color }),
                autoCapitalize: 'characters',
                style: { color: '#D6E3F4', backgroundColor: '#1B2336', borderRadius: 10, padding: 10 },
            }),
            stepper('opacity', 'Opacity %', 10, 100),
            stepper('corner', 'Bubble roundness', 2, 30),
            stepper('avatar', 'Avatar roundness', 5, 50),
            label('Restart the app to apply changes.'))
    },
})
