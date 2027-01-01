package swift2java

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Views without a phone: what they are made of, and whether their state changes. */
class ViewTest {

    /** Writes the tree of a view: kinds, texts and what stands within. */
    private class Tree(private val l: ClassLoader) {
        private val node = l.loadClass("com.akezhan.swift.ui.Node"); private val view = l.loadClass("com.akezhan.swift.ui.View")
        private val content = l.loadClass("com.akezhan.swift.ui.Content0"); private val views = l.loadClass("com.akezhan.swift.ui.Views")
        fun write(v: Any?): String = when {
            v == null -> "-"
            node.isInstance(v) -> {
                val of = node.getField("of").get(v); val kind = node.getField("kind").get(v) as String
                val a = (node.getField("args").get(v) as Array<*>)
                if (of != null) write(of) + "." + kind + a.filter { it != null && (node.isInstance(it) || it is String || it is Number || it is Boolean) }.joinToString(",", "(", ")") { write(it) }
                else if (kind == "ForEach") { val f = a[2]!!; val b = views.getConstructor(); (l.loadClass("com.akezhan.swift.Seq").getDeclaredMethod("list").also { it.isAccessible = true }.invoke(a[0]) as List<*>).joinToString(" ") { e -> val x = b.newInstance(); f.javaClass.methods.first { it.name == "build" && !it.isBridge }.also { it.isAccessible = true }.invoke(f, x, e); items(x) } }
                else kind + a.filterNotNull().filter { !it.javaClass.isSynthetic || content.isInstance(it) }.joinToString(",", "(", ")") { write(it) }
            }
            content.isInstance(v) -> "{" + items(views.getMethod("read", content).invoke(null, v)) + "}"
            view.isInstance(v) -> write(view.getMethod("getBody").invoke(v))
            v.javaClass.name.startsWith("com.akezhan.swift.ui.Binding") -> "$" + v.javaClass.getMethod("get").invoke(v)
            else -> v.toString()
        }
        private fun items(x: Any?): String { val all = if (x is List<*>) x else views.getField("items").get(x) as List<*>; return all.joinToString(" ") { write(it!!.javaClass.getField("view").get(it)) } }
    }

    private fun load(swift: String) = Runner.compiled(Runner.java(swift.trimIndent().replace("§", "$")))
    private fun make(l: ClassLoader, name: String): Any = l.loadClass("demo.$name").getMethod("make").invoke(null)

    @Test fun counter() {
        val l = load("""
            import SwiftUI
            struct Counter: View {
                @State private var count = 0
                @State private var on = false
                let names = ["a", "b"]
                var body: some View {
                    VStack(spacing: 12) {
                        Text("Taps: \(count)").font(.title.bold()).foregroundStyle(.secondary)
                        if count > 0 { Text("more") } else { Text("none") }
                        ForEach(names, id: \.self) { n in Text(n) }
                        Toggle("On", isOn: §on)
                        Button("Tap") { count += 1 }
                            .buttonStyle(.borderedProminent)
                    }
                    .padding(.horizontal, 16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                func tap() { count += 1; on.toggle() }
            }

        """)
        val v = make(l, "Counter"); val t = Tree(l)
        val none = "VStack(center,12.0,{Text(Taps: 0).font(Font+(Font(title),weight,bold)).foregroundStyle(Color(secondary)) Text(none) Text(a) Text(b) ToggleisOn(On,\$false) Button(Tap).buttonStyle(borderedProminent)}).padding(horizontal,16.0).frameminWidthMaxWidthMinHeightMaxHeightAlignment(Infinity,leading)"
        assertEquals(none, t.write(v))
        v.javaClass.getMethod("tap").invoke(v)
        assertEquals(none.replace("Taps: 0", "Taps: 1").replace("none", "more").replace("false", "true"), t.write(v))
    }

    @Test fun models() {
        val l = load("""
            import SwiftUI
            struct Song: Identifiable { let id: Int; var title: String; var liked = false }
            final class Player: ObservableObject {
                @Published var songs = [Song(id: 1, title: "Arcade"), Song(id: 2, title: "Ruby")]
                @Published var now: Song?
                @Published var volume = 0.5
                func like(_ s: Song) { if let i = songs.firstIndex(where: { §0.id == s.id }) { songs[i].liked.toggle() } }
            }
            struct Row: View {
                @Binding var song: Song
                var tap: () -> Void = {}
                var body: some View {
                    HStack {
                        VStack(alignment: .leading) { Text(song.title); Text(song.liked ? "liked" : "plain").font(.caption) }
                        Spacer()
                        Image(systemName: song.liked ? "heart.fill" : "heart").onTapGesture { song.liked.toggle(); tap() }
                    }
                }
            }
            struct Card<Content: View>: View {
                let title: String
                @ViewBuilder let content: () -> Content
                var body: some View { VStack { Text(title); content() }.background(.thinMaterial, in: RoundedRectangle(cornerRadius: 20)) }
            }
            struct Screen: View {
                @StateObject private var player = Player()
                @AppStorage("tab") private var tab = 1
                var body: some View {
                    NavigationStack {
                        List {
                            Section("Songs") {
                                ForEach(player.songs) { s in
                                    Button { player.now = s; player.like(s) } label: { Text(s.title) }
                                }
                            }
                            Section { Slider(value: §player.volume, in: 0...1) } header: { Text("Volume") }
                            switch player.now { case .some(let s): Text(s.title); case .none: EmptyView() }
                        }
                        .navigationTitle("Songs \(tab)")
                        .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Add", action: add) } }
                    }
                }
                private func add() { withAnimation(.spring()) { player.songs.append(Song(id: player.songs.count + 1, title: "New")) } }
                func go() { add(); player.like(player.songs[2]); player.now = player.songs[2]; tab = 5 }
            }
        """.trimIndent())
        val v = make(l, "Screen"); val t = Tree(l)
        assertTrue(t.write(v), t.write(v).contains("Section(Songs,{Button({Text(Arcade)}) Button({Text(Ruby)})}) Section({Text(Volume)},{Slider(\$0.5,0.0...1.0)}) EmptyView()"))
        v.javaClass.getMethod("go").invoke(v)
        val s = t.write(v)
        assertTrue(s, s.contains("Button({Text(New)})})") && s.contains("Text(New)}).navigationTitle(Songs 5)"))
    }
}
