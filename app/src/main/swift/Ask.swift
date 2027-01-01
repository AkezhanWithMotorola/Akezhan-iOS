// The questions of the app. They look the same whatever the app itself is dressed in: this is the interface of Swift, not that of a theme.
import SwiftUI

/// What stands between the title and the buttons, from top to bottom.
struct AskItem: Identifiable {
    enum Kind { case note, wrong, field, turn, choice, button, songs, busy }

    let id: String
    let kind: Kind
    var title = ""
    var text = ""
    var hint = ""
    var isOn = false
    var isRed = false
    var names: [String] = []
    var songs: [Song] = []
    var chosen: Set<String> = []
    var said: (String) -> Void = { _ in }
    var act: () -> Void = {}

    static func note(_ text: String) -> AskItem { AskItem(id: "note " + text, kind: .note, text: text) }
    static func wrong(_ text: String) -> AskItem { AskItem(id: "wrong", kind: .wrong, text: text) }
    static func busy() -> AskItem { AskItem(id: "busy", kind: .busy) }
    /// `secret`: dots instead of letters.
    static func field(_ title: String, _ text: String, _ hint: String, _ secret: Bool, _ wrong: Bool, _ said: @escaping (String) -> Void) -> AskItem {
        AskItem(id: "field " + title, kind: .field, title: title, text: text, hint: hint, isOn: secret, isRed: wrong, said: said)
    }
    static func turn(_ title: String, _ on: Bool, _ act: @escaping () -> Void) -> AskItem { AskItem(id: "turn " + title, kind: .turn, title: title, isOn: on, act: act) }
    static func choice(_ title: String, _ names: [String], _ chosen: String, _ said: @escaping (String) -> Void) -> AskItem {
        AskItem(id: "choice " + title, kind: .choice, title: title, text: chosen, names: names, said: said)
    }
    /// `strong`: the one which most will want.
    static func button(_ title: String, _ strong: Bool, _ red: Bool, _ act: @escaping () -> Void) -> AskItem {
        AskItem(id: "button " + title, kind: .button, title: title, isOn: strong, isRed: red, act: act)
    }
    static func songs(_ title: String, _ songs: [Song], _ chosen: Set<String>, _ said: @escaping (String) -> Void) -> AskItem {
        AskItem(id: "songs", kind: .songs, title: title, songs: songs, chosen: chosen, said: said)
    }
}

/// A question as the app asks it. The app changes it while it stands there, and decides itself when it goes.
@Observable final class Ask {
    var title = ""
    var message: String?
    var yes = ""
    var no: String?
    var isRed = false
    /// Whether the answer may be given.
    var isReady = true
    /// While something is done nothing else can be touched.
    var isBusy = false
    var items: [AskItem] = []
    /// What stands in the fields: the letters are there before the app has heard of them.
    private var typed: [String: String] = [:]
    @ObservationIgnored var confirm: () -> Void = {}
    @ObservationIgnored var leave: () -> Void = {}

    func tell(_ title: String, _ message: String?, _ yes: String, _ no: String?, _ red: Bool, _ ready: Bool, _ busy: Bool, _ items: [AskItem]) {
        self.title = title
        self.message = message
        self.yes = yes
        self.no = no
        isRed = red
        isReady = ready
        isBusy = busy
        self.items = items
        for i in items where i.kind == .field && typed[i.id] != i.text { typed[i.id] = i.text }
    }

    func text(_ item: AskItem) -> Binding<String> {
        Binding(get: { self.typed[item.id] ?? "" }, set: {
            self.typed[item.id] = $0
            item.said($0)
        })
    }

    func answer() { if isReady && !isBusy { confirm() } }
}

struct AskScreen: View {
    let ask: Ask
    @State private var isShown = false

    var body: some View {
        ZStack {
            Color.black.opacity(isShown ? 0.32 : 0).ignoresSafeArea()
            GeometryReader { room in
                ScrollView(showsIndicators: false) {
                    ZStack {
                        Color.black.opacity(0.001).onTapGesture { ask.leave() }
                        // What misses a button does not reach what lies behind the card.
                        AskCard(ask: ask)
                            .onTapGesture {}
                            .frame(width: min(room.size.width - 48, 330))
                            .scaleEffect(isShown ? 1 : 1.14)
                            .opacity(isShown ? 1 : 0)
                            .padding(.vertical, 24)
                    }
                    .frame(width: room.size.width)
                    .frame(minHeight: room.size.height)
                }
                .scrollBounceBehavior(.basedOnSize)
            }
        }
        .tint(.blue)
        .onAppear { withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) { isShown = true } }
    }
}

struct AskCard: View {
    let ask: Ask

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(alignment: .leading, spacing: 6) {
                Text(ask.title).font(.system(size: 18, weight: .semibold))
                if let m = ask.message { Text(m).font(.system(size: 15)).foregroundStyle(.secondary) }
            }
            .padding(.horizontal, 10)
            .padding(.top, 8)
            if !ask.items.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(ask.items) { item in AskRow(ask: ask, item: item) }
                }
                .padding(.top, 14)
            }
            buttons.padding(.top, 20)
        }
        .padding(14)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 34))
        .overlay { RoundedRectangle(cornerRadius: 34).strokeBorder(.primary.opacity(0.07), lineWidth: 0.5) }
        .shadow(color: .black.opacity(0.22), radius: 30, y: 14)
    }

    /// Long words do not fit side by side.
    private var buttons: some View {
        Group {
            if let no = ask.no {
                if max(no.count, ask.yes.count) > 14 {
                    VStack(spacing: 8) { yes; plain(no) }
                } else {
                    HStack(spacing: 8) { plain(no); yes }
                }
            } else { yes }
        }
    }

    /// Among choices of their own the last button only closes.
    private var closes: Bool { ask.no == nil && ask.items.contains { $0.kind == .button && $0.isOn } }

    private var yes: some View {
        Button { ask.answer() } label: { Text(ask.yes).foregroundStyle(ask.isRed ? .red : closes ? .primary : .white) }
            .buttonStyle(AskButton(fill: ask.isRed ? Color.red.opacity(0.14) : closes ? Color(.tertiarySystemFill) : Color.accentColor, strong: !closes))
            .disabled(!ask.isReady || ask.isBusy)
            .opacity(ask.isReady && !ask.isBusy ? 1 : 0.4)
    }

    private func plain(_ name: String) -> some View {
        Button { ask.leave() } label: { Text(name) }
            .buttonStyle(AskButton(fill: Color(.tertiarySystemFill), strong: false))
    }
}

struct AskButton: ButtonStyle {
    let fill: Color
    let strong: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 17, weight: strong ? .semibold : .medium))
            .multilineTextAlignment(.center)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(fill, in: RoundedRectangle(cornerRadius: 25))
            .opacity(configuration.isPressed ? 0.62 : 1)
            .scaleEffect(configuration.isPressed ? 0.97 : 1)
            .animation(.spring(response: 0.28, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

struct AskRow: View {
    let ask: Ask
    let item: AskItem

    var body: some View {
        switch item.kind {
        case .note: Text(item.text).font(.system(size: 14)).foregroundStyle(.secondary).padding(.horizontal, 10)
        case .wrong: Text(item.text).font(.system(size: 14)).foregroundStyle(.red).padding(.horizontal, 10)
        case .busy: HStack { Spacer(); ProgressView(); Spacer() }.padding(.vertical, 6)
        case .field: field
        case .turn: Toggle(item.title, isOn: Binding(get: { item.isOn }, set: { _ in item.act() })).font(.system(size: 16)).padding(.horizontal, 10).padding(.vertical, 2).onTapGesture { item.act() }
        case .choice: choice
        case .button:
            Button { item.act() } label: { Text(item.title).foregroundStyle(item.isRed ? .red : item.isOn ? .white : .tint) }
                .buttonStyle(AskButton(fill: item.isOn ? Color.accentColor : item.isRed ? Color.red.opacity(0.14) : Color(.tertiarySystemFill), strong: item.isOn))
                .disabled(ask.isBusy)
                .opacity(ask.isBusy ? 0.4 : 1)
        case .songs: songs
        }
    }

    private var field: some View {
        VStack(alignment: .leading, spacing: 4) {
            if !item.hint.isEmpty { Text(item.title).font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 10) }
            Group {
                if item.isOn { SecureField(item.hint.isEmpty ? item.title : item.hint, text: ask.text(item)) } else { TextField(item.hint.isEmpty ? item.title : item.hint, text: ask.text(item)) }
            }
            .font(.system(size: 17))
            .padding(.horizontal, 16)
            .frame(height: 48)
            .background(Color(.tertiarySystemFill), in: Capsule())
            .overlay { if item.isRed { Capsule().strokeBorder(.red.opacity(0.8), lineWidth: 1.5) } }
            .onSubmit { ask.answer() }
            .disabled(ask.isBusy)
        }
    }

    private var choice: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !item.title.isEmpty { Text(item.title).font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 10) }
            Picker(item.title, selection: Binding(get: { item.text }, set: { item.said($0) })) {
                ForEach(item.names, id: \.self) { name in Text(name).tag(name) }
            }
            .pickerStyle(.segmented)
            .disabled(ask.isBusy)
        }
    }

    private var songs: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(item.title).font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 10)
            List {
                ForEach(item.songs) { song in
                    let on = item.chosen.contains(song.id)
                    Button { item.said(song.id) } label: {
                        HStack(spacing: 10) {
                            Cover(song: song, size: 38, radius: 7)
                            VStack(alignment: .leading, spacing: 1) {
                                Text(song.title).font(.system(size: 15)).foregroundStyle(.primary)
                                Text(song.artist).font(.system(size: 13)).foregroundStyle(.secondary)
                            }
                            .lineLimit(1)
                            Spacer()
                            Image(systemName: on ? "checkmark.circle.fill" : "circle").font(.system(size: 20)).foregroundStyle(on ? .tint : .tertiary)
                        }
                    }
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .frame(height: Double(min(4, item.songs.count)) * 56)
            .clipShape(RoundedRectangle(cornerRadius: 20))
        }
    }
}
