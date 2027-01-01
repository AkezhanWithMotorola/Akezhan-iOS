// The sleep timer. One and the same in both interfaces of the app.
import SwiftUI

/// Whoever can stop the music after a while.
protocol Sleeper: AnyObject {
    /// Seconds until the music stops; nil when it goes on.
    var sleepLeft: Int? { get }
    /// How many seconds there were in the beginning.
    var sleepTotal: Int { get }
    /// Stops the music in so many minutes, nil never.
    func sleep(_ minutes: Int?)
    /// The words in the language of the app.
    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String
}

/// What the usual interface tells about it, and what it wants to hear.
@Observable final class SleepTimer: Sleeper {
    private(set) var sleepLeft: Int?
    private(set) var sleepTotal = 0
    private var language: Any?
    @ObservationIgnored var set: (Int?) -> Void = { _ in }
    @ObservationIgnored var leave: () -> Void = {}

    func tell(_ left: Int?, _ total: Int, _ language: Any?) {
        if sleepLeft != left { sleepLeft = left }
        if sleepTotal != total { sleepTotal = total }
        self.language = language
    }

    func sleep(_ minutes: Int?) { set(minutes) }
    func say(_ ru: String, _ en: String, _ uk: String, _ de: String, _ pl: String) -> String { said(language, ru, en, uk, de, pl) }
}

/// The sheet over a page of the usual interface.
struct SleepTimerDoor: View {
    let timer: SleepTimer
    @State private var shown = false

    var body: some View {
        Color.clear
            .onAppear { shown = true }
            .sheet(isPresented: $shown) {
                SleepTimerView(sleeper: timer)
                    .onDisappear { timer.leave() }
            }
    }
}

struct SleepTimerView: View {
    let sleeper: any Sleeper
    @Environment(\.dismiss) private var dismiss
    @AppStorage("sleepHours") private var hours = 0
    @AppStorage("sleepMinutes") private var minutes = 30

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Text(sleeper.say("Таймер сна", "Sleep timer", "Таймер сну", "Schlaftimer", "Wyłącznik czasowy")).font(.headline)
                HStack {
                    Spacer()
                    Button { dismiss() } label: { Image(systemName: "xmark").font(.system(size: 15, weight: .bold)).foregroundStyle(.secondary).frame(width: 34, height: 34).background(Color("fill"), in: Circle()) }
                        .buttonStyle(Sinking())
                        .accessibilityLabel(sleeper.say("Закрыть", "Close", "Закрити", "Schließen", "Zamknij"))
                }
            }
            .frame(height: 44)
            // On a phone which lies on its side the buttons stand beside the drums, not under them.
            GeometryReader { g in
                let low = g.size.width > 480 && g.size.height < 350
                VStack(spacing: 0) {
                    if let left = sleeper.sleepLeft { SleepRing(sleeper: sleeper, left: left, low: low).transition(.opacity) } else if low { lowChoice.transition(.opacity) } else { choice.transition(.opacity) }
                }
                .frame(maxWidth: .infinity)
            }
        }
        .padding(.horizontal, 24)
        .frame(maxWidth: 640, maxHeight: .infinity, alignment: .top)
        .tint(.indigo)
        .presentationDetents([.height(416)])
    }

    private var choice: some View {
        VStack(spacing: 14) {
            VStack(spacing: 0) {
                question
                drums
            }
            times
            begin
        }
        .frame(maxWidth: 420)
    }

    private var lowChoice: some View {
        HStack(spacing: 24) {
            drums.frame(maxWidth: .infinity)
            VStack(spacing: 14) {
                question
                times
                begin
            }
            .frame(maxWidth: .infinity)
        }
    }

    private var question: some View { Text(sleeper.say("Через сколько остановить музыку", "When to stop the music", "Через скільки зупинити музику", "Wann die Musik aufhören soll", "Po jakim czasie zatrzymać muzykę")).font(.subheadline).foregroundStyle(.secondary) }

    private var drums: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 10).fill(Color("faintFill")).frame(height: 34)
            HStack(spacing: 0) {
                wheel($hours, 0..<12, sleeper.say("ч", "h", "год", "Std.", "godz."), sleeper.say("Часы", "Hours", "Години", "Stunden", "Godziny"))
                wheel($minutes, 0..<60, sleeper.say("мин", "min", "хв", "Min.", "min"), sleeper.say("Минуты", "Minutes", "Хвилини", "Minuten", "Minuty"))
            }
        }
        .frame(height: 194)
    }

    private var times: some View {
        HStack(spacing: 8) {
            ForEach([5, 15, 30, 45, 60], id: \.self) { m in
                Button { start(m) } label: { Text("\(m)").font(.system(size: 17, weight: .semibold)).monospacedDigit().foregroundStyle(.tint).frame(maxWidth: .infinity, minHeight: 44).background(Color("fill"), in: Capsule()) }
                    .buttonStyle(Sinking())
                    .accessibilityLabel("\(m) " + sleeper.say("мин", "min", "хв", "Min.", "min"))
            }
        }
    }

    private var begin: some View {
        Button { start(hours * 60 + minutes) } label: { SleepButton(name: sleeper.say("Начать", "Start", "Почати", "Starten", "Rozpocznij"), fill: .indigo, ink: .white) }
            .buttonStyle(Sinking())
            .disabled(hours * 60 + minutes == 0)
    }

    private func wheel(_ value: Binding<Int>, _ all: Range<Int>, _ unit: String, _ name: String) -> some View {
        ZStack {
            Picker(name, selection: value) { ForEach(all) { n in Text("\(n)").monospacedDigit().tag(n) } }
                .pickerStyle(.wheel)
                .scrollContentBackground(.hidden)
                .accessibilityLabel(name)
            Text(unit).font(.system(size: 17, weight: .semibold)).offset(x: 40)
        }
        .frame(maxWidth: .infinity)
    }

    private func start(_ m: Int) { withAnimation(.easeInOut(duration: 0.3)) { sleeper.sleep(m) } }
}

/// The time which is left, as a ring that runs out around the moon.
struct SleepRing: View {
    let sleeper: any Sleeper
    let left: Int
    let low: Bool

    var body: some View {
        if low {
            HStack(spacing: 30) {
                ring(210)
                VStack(spacing: 12) {
                    more
                    off
                }
                .frame(maxWidth: 260)
            }
        } else {
            VStack(spacing: 30) {
                ring(236).padding(.top, 12)
                HStack(spacing: 12) {
                    off
                    more
                }
                .frame(maxWidth: 420)
            }
        }
    }

    private func ring(_ size: Double) -> some View {
        let part = min(1, Double(left) / Double(max(1, max(left, sleeper.sleepTotal))))
        return ZStack {
            Circle().stroke(Color("fill"), lineWidth: 10)
            Circle().trim(from: 0, to: part).stroke(.indigo, lineWidth: 10).rotationEffect(.degrees(-90)).animation(.linear(duration: 1), value: part)
            VStack(spacing: 6) {
                Image(systemName: "moon.zzz.fill").font(.system(size: 26)).foregroundStyle(.indigo)
                Text(time).font(.system(size: 42, weight: .light)).monospacedDigit()
                Text(sleeper.say("потом тишина", "then silence", "потім тиша", "dann Stille", "potem cisza")).font(.footnote).foregroundStyle(.secondary)
            }
        }
        .frame(width: size, height: size)
        .accessibilityLabel(sleeper.say("Осталось", "Left", "Залишилося", "Noch", "Zostało") + " " + time)
    }

    private var off: some View {
        Button { withAnimation(.easeInOut(duration: 0.3)) { sleeper.sleep(nil) } } label: { SleepButton(name: sleeper.say("Выключить", "Turn off", "Вимкнути", "Ausschalten", "Wyłącz"), fill: .red.opacity(0.16), ink: .red) }
            .buttonStyle(Sinking())
    }

    private var more: some View {
        Button { sleeper.sleep((left + 59) / 60 + 5) } label: { SleepButton(name: "+5 " + sleeper.say("мин", "min", "хв", "Min.", "min"), fill: .indigo.opacity(0.2), ink: .indigo) }
            .buttonStyle(Sinking())
    }

    private var time: String { left >= 3600 ? String(format: "%d:%02d:%02d", left / 3600, left / 60 % 60, left % 60) : String(format: "%d:%02d", left / 60, left % 60) }
}

struct SleepButton: View {
    let name: String
    let fill: Color
    let ink: Color
    var body: some View { Text(name).font(.system(size: 17, weight: .semibold)).lineLimit(1).foregroundStyle(ink).frame(maxWidth: .infinity, minHeight: 50).background(fill, in: Capsule()) }
}
