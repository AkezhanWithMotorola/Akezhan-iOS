// The way from the app to what is written in Swift: a view of Android with a view of SwiftUI in it.
import SwiftUI

/// One place on the screen which Swift draws.
final class Door {
    private let context: Context
    private let language: Any?
    /// The songs whose covers are shown there.
    private let songs: (String) -> Song?
    private let scope = Scope()

    init(context: Context, language: Any?, songs: @escaping (String) -> Song?) {
        self.context = context
        self.language = language
        self.songs = songs
    }

    /// Before anything that is watched is made.
    static func prepare(_ context: Context) { connect(context) }

    func host(context: Context, view: any View, dark: Bool, close: @escaping () -> Void) -> Host {
        give(context)
        let h = Host(app: view, dark: dark, close: close)
        let app = self.context, songs = songs, scope = scope, language = language
        h.words = { Door.word($0, language) }
        h.buzzes = { [unowned h] kind in feel(h, kind == "on" ? "ON" : kind == "off" ? "OFF" : kind == "snap" ? "SNAP" : "TICK") }
        h.covers = { id, side, ready in songs(id).flatMap { cover(app, scope, $0, side, ready) } }
        return h
    }

    func leave() { scope.end() }

    /// What the engine itself has to say.
    private static func word(_ name: String, _ l: Any?) -> String {
        switch name {
        case "back": said(l, "Назад", "Back", "Назад", "Zurück", "Wstecz")
        case "cancel": said(l, "Отмена", "Cancel", "Скасувати", "Abbrechen", "Anuluj")
        case "delete": said(l, "Удалить", "Delete", "Видалити", "Löschen", "Usuń")
        case "copy": said(l, "Скопировать", "Copy", "Копіювати", "Kopieren", "Kopiuj")
        case "cut": said(l, "Вырезать", "Cut", "Вирізати", "Ausschneiden", "Wytnij")
        default: said(l, "Вставить", "Paste", "Вставити", "Einsetzen", "Wklej")
        }
    }
}
