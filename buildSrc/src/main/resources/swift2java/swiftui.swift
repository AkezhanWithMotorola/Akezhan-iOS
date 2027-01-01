// What the translator knows about SwiftUI. A @node becomes Node.of("Text", …), a @mod Node.mod(view, "padding", …);
// SwiftUiScreen draws them.

@java("Content0", "Content0") struct Content {}
@java("View", "View") protocol View {}
@java("Node", "Node") protocol ShapeStyle {
    @code("Node.color(\"red\")") static var red: Color { get }
    @code("Node.color(\"orange\")") static var orange: Color { get }
    @code("Node.color(\"yellow\")") static var yellow: Color { get }
    @code("Node.color(\"green\")") static var green: Color { get }
    @code("Node.color(\"mint\")") static var mint: Color { get }
    @code("Node.color(\"teal\")") static var teal: Color { get }
    @code("Node.color(\"cyan\")") static var cyan: Color { get }
    @code("Node.color(\"blue\")") static var blue: Color { get }
    @code("Node.color(\"indigo\")") static var indigo: Color { get }
    @code("Node.color(\"purple\")") static var purple: Color { get }
    @code("Node.color(\"pink\")") static var pink: Color { get }
    @code("Node.color(\"brown\")") static var brown: Color { get }
    @code("Node.color(\"white\")") static var white: Color { get }
    @code("Node.color(\"black\")") static var black: Color { get }
    @code("Node.color(\"gray\")") static var gray: Color { get }
    @code("Node.color(\"clear\")") static var clear: Color { get }
    @code("Node.color(\"primary\")") static var primary: Color { get }
    @code("Node.color(\"secondary\")") static var secondary: Color { get }
    @code("Node.color(\"tertiary\")") static var tertiary: Color { get }
    @code("Node.color(\"accent\")") static var tint: Color { get }
    @code("Node.color(\"thin\")") static var ultraThinMaterial: Color { get }
    @code("Node.color(\"thin\")") static var thinMaterial: Color { get }
    @code("Node.color(\"regular\")") static var regularMaterial: Color { get }
    @code("Node.color(\"thick\")") static var thickMaterial: Color { get }
}
@node struct Color: View, ShapeStyle, Hashable {
    @code("Node.of(\"ColorredGreenBlueOpacity\", (($0 >> 16) & 255) / 255.0, (($0 >> 8) & 255) / 255.0, ($0 & 255) / 255.0, 1.0)") init(hex: Int)
    init(red: Double, green: Double, blue: Double, opacity: Double = 1)
    init(hue: Double, saturation: Double, brightness: Double, opacity: Double = 1)
    init(white: Double)
    @code("Node.color($0)") init(_ name: String)
    @code("Node.color($0)") init(_ system: UIColor)
    @code("Node.color(\"accent\")") static var accentColor: Color { get }
    @code("Node.of(\"Color+\", $self, $0)") func opacity(_ v: Double) -> Color
}
/// The colours which the system has for grounds and fills: `Color(.systemBackground)`.
@java("String", "String") @words struct UIColor: Hashable {
    static var systemBackground: UIColor { get }
    static var secondarySystemBackground: UIColor { get }
    static var systemGroupedBackground: UIColor { get }
    static var secondarySystemGroupedBackground: UIColor { get }
    static var tertiarySystemGroupedBackground: UIColor { get }
    static var systemFill: UIColor { get }
    static var secondarySystemFill: UIColor { get }
    static var tertiarySystemFill: UIColor { get }
    static var separator: UIColor { get }
    static var label: UIColor { get }
    static var secondaryLabel: UIColor { get }
}
@node struct LinearGradient: View, ShapeStyle {
    init(colors: [Color], startPoint: UnitPoint, endPoint: UnitPoint)
}
@node struct RadialGradient: View, ShapeStyle {
    init(colors: [Color], center: UnitPoint, startRadius: Double, endRadius: Double)
}
@java("String", "String") @words struct UnitPoint: Hashable {
    static var top: UnitPoint { get }
    static var bottom: UnitPoint { get }
    static var leading: UnitPoint { get }
    static var trailing: UnitPoint { get }
    static var center: UnitPoint { get }
    static var topLeading: UnitPoint { get }
    static var topTrailing: UnitPoint { get }
    static var bottomLeading: UnitPoint { get }
    static var bottomTrailing: UnitPoint { get }
}
@java("String", "String") @words struct Alignment: Hashable {
    static var top: Alignment { get }
    static var bottom: Alignment { get }
    static var leading: Alignment { get }
    static var trailing: Alignment { get }
    static var center: Alignment { get }
    static var topLeading: Alignment { get }
    static var topTrailing: Alignment { get }
    static var bottomLeading: Alignment { get }
    static var bottomTrailing: Alignment { get }
}
@java("String", "String") @words struct HorizontalAlignment: Hashable {
    static var leading: HorizontalAlignment { get }
    static var center: HorizontalAlignment { get }
    static var trailing: HorizontalAlignment { get }
}
@java("String", "String") @words struct VerticalAlignment: Hashable {
    static var top: VerticalAlignment { get }
    static var center: VerticalAlignment { get }
    static var bottom: VerticalAlignment { get }
    static var firstTextBaseline: VerticalAlignment { get }
}
@java("String", "String") @words struct TextAlignment: Hashable {
    static var leading: TextAlignment { get }
    static var center: TextAlignment { get }
    static var trailing: TextAlignment { get }
}
@java("String", "String") @words struct Axis: Hashable {
    static var vertical: Axis { get }
    static var horizontal: Axis { get }
}
@java("String", "String") @words struct Edges: Hashable {
    static var all: Edges { get }
    static var horizontal: Edges { get }
    static var vertical: Edges { get }
    static var top: Edges { get }
    static var bottom: Edges { get }
    static var leading: Edges { get }
    static var trailing: Edges { get }
}
@java("String", "String") @words struct FontWeight: Hashable {
    static var ultraLight: FontWeight { get }
    static var light: FontWeight { get }
    static var regular: FontWeight { get }
    static var medium: FontWeight { get }
    static var semibold: FontWeight { get }
    static var bold: FontWeight { get }
    static var heavy: FontWeight { get }
    static var black: FontWeight { get }
}
@java("String", "String") @words struct FontDesign: Hashable {
    static var rounded: FontDesign { get }
    static var monospaced: FontDesign { get }
    static var serif: FontDesign { get }
}
@node struct Font: Hashable {
    typealias Weight = FontWeight
    @code("Node.of(\"Font\", \"largeTitle\")") static var largeTitle: Font { get }
    @code("Node.of(\"Font\", \"title\")") static var title: Font { get }
    @code("Node.of(\"Font\", \"title2\")") static var title2: Font { get }
    @code("Node.of(\"Font\", \"title3\")") static var title3: Font { get }
    @code("Node.of(\"Font\", \"headline\")") static var headline: Font { get }
    @code("Node.of(\"Font\", \"subheadline\")") static var subheadline: Font { get }
    @code("Node.of(\"Font\", \"body\")") static var body: Font { get }
    @code("Node.of(\"Font\", \"callout\")") static var callout: Font { get }
    @code("Node.of(\"Font\", \"footnote\")") static var footnote: Font { get }
    @code("Node.of(\"Font\", \"caption\")") static var caption: Font { get }
    @code("Node.of(\"Font\", \"caption2\")") static var caption2: Font { get }
    @code("Node.of(\"Font\", $0, $1, $2)") static func system(size: Double, weight: Weight = .regular, design: FontDesign? = nil) -> Font
    @code("Node.of(\"Font+\", $self, \"weight\", $0)") func weight(_ w: FontWeight) -> Font
    @code("Node.of(\"Font+\", $self, \"weight\", \"bold\")") func bold() -> Font
    @code("Node.of(\"Font+\", $self, \"italic\", null)") func italic() -> Font
    @code("Node.of(\"Font+\", $self, \"digits\", null)") func monospacedDigit() -> Font
}
@node struct Angle: Hashable {
    @code("Node.of(\"Angle\", $0)") static func degrees(_ v: Double) -> Angle
    @code("Node.of(\"Angle\", Math.toDegrees($0))") static func radians(_ v: Double) -> Angle
}
@node struct Animation: Hashable {
    @code("Node.of(\"Animation\", \"default\", 0.35)") static var `default`: Animation { get }
    @code("Node.of(\"Animation\", \"spring\", 0.5)") static var spring: Animation { get }
    @code("Node.of(\"Animation\", \"spring\", 0.5)") static func spring() -> Animation
    @code("Node.of(\"Animation\", \"spring\", $0, $1)") static func spring(response: Double, dampingFraction: Double) -> Animation
    @code("Node.of(\"Animation\", \"bouncy\", 0.5)") static var bouncy: Animation { get }
    @code("Node.of(\"Animation\", \"spring\", 0.35)") static var snappy: Animation { get }
    @code("Node.of(\"Animation\", \"easeInOut\", 0.35)") static var easeInOut: Animation { get }
    @code("Node.of(\"Animation\", \"easeInOut\", $0)") static func easeInOut(duration: Double) -> Animation
    @code("Node.of(\"Animation\", \"easeOut\", $0)") static func easeOut(duration: Double) -> Animation
    @code("Node.of(\"Animation\", \"linear\", $0)") static func linear(duration: Double) -> Animation
}
@code("Anim.run($0, $1)") func withAnimation(_ how: Animation? = .default, _ f: () -> Void)

@java("Binding", "Binding") struct Binding<Value> {
    @code("Binding.both($0, $1)") init(get: () -> Value, set: (Value) -> Void)
    @code("Binding.of(() -> $0, v -> {})") static func constant(_ v: Value) -> Binding<Value>
    @code("$self.get()", "$self.set($value)") var wrappedValue: Value { get nonmutating set }
}
@java("State", "State") struct State<Value> {
    @code("State.of($0)") init(initialValue v: Value)
    @code("State.of($0)") init(wrappedValue v: Value)
}
@java("GeometryProxy", "GeometryProxy") struct GeometryProxy { @code("$self.size") var size: CGSize { get } }
@java("CGSize", "CGSize") struct CGSize: Hashable {
    @code("new CGSize($0, $1)") init(width: Double, height: Double)
    @code("CGSize.zero") static var zero: CGSize { get }
    @code("$self.width") var width: Double { get }
    @code("$self.height") var height: Double { get }
}
@java("CGPoint", "CGPoint") struct CGPoint: Hashable {
    @code("new CGPoint($0, $1)") init(x: Double, y: Double)
    @code("$self.x") var x: Double { get }
    @code("$self.y") var y: Double { get }
}
@java("Drag", "Drag") struct DragValue {
    @code("$self.location") var location: CGPoint { get }
    @code("$self.startLocation") var startLocation: CGPoint { get }
    @code("$self.translation") var translation: CGSize { get }
    @code("$self.velocity") var velocity: CGSize { get }
}
@node struct DragGesture {
    init(minimumDistance: Double = 10)
    @mod func onChanged(_ f: (DragValue) -> Void) -> DragGesture
    @mod func onEnded(_ f: (DragValue) -> Void) -> DragGesture
}
@node struct Glass: Hashable {
    @code("Node.of(\"Glass\")") static var regular: Glass { get }
    @code("Node.of(\"Glass\")") static var clear: Glass { get }
    @code("Node.of(\"Glass+\", $self, $0)") func tint(_ c: Color?) -> Glass
    @code("$self") func interactive() -> Glass
}
@java("String", "String") @words struct Transition: Hashable {
    static var opacity: Transition { get }
    static var scale: Transition { get }
    static var slide: Transition { get }
    static var identity: Transition { get }
}
@java("String", "String") @words struct ColorScheme: Hashable {
    static var light: ColorScheme { get }
    static var dark: ColorScheme { get }
}
@java("F0<Void>", "F0<Void>") struct DismissAction { @code("$self.call()") func callAsFunction() }
struct EnvironmentValues {
    @code("(String) h$.environment(\"colorScheme\")") var colorScheme: ColorScheme { get }
    @code("(F0<Void>) h$.environment(\"dismiss\")") var dismiss: DismissAction { get }
}

// Views

@node struct Text: View {
    init(_ text: String)
    @code("Node.of(\"Text\", $0)") init(verbatim text: String)
}
@node struct Image: View {
    init(systemName: String)
    init(_ name: String)
    @mod func resizable() -> Image
}
@node struct Label: View {
    init(_ text: String, systemImage: String)
    init(@ViewBuilder title: () -> Content, @ViewBuilder icon: () -> Content)
}
@java("String", "String") @words struct ButtonRole: Hashable {
    static var destructive: ButtonRole { get }
    static var cancel: ButtonRole { get }
}
@node struct Button: View {
    @code("Node.of(\"Button\", $0, null, $1)") init(_ title: String, action: () -> Void)
    @code("Node.of(\"Button\", $0, $1, $2)") init(_ title: String, role: ButtonRole?, action: () -> Void)
    @code("Node.of(\"Button\", Node.of(\"LabelsystemImage\", $0, $1), null, $2)") init(_ title: String, systemImage: String, action: () -> Void)
    @code("Node.of(\"Button\", Node.of(\"LabelsystemImage\", $0, $1), $2, $3)") init(_ title: String, systemImage: String, role: ButtonRole?, action: () -> Void)
    @code("Node.of(\"Button\", $1, null, $0)") init(action: () -> Void, @ViewBuilder label: () -> Content)
    @code("Node.of(\"Button\", $2, $0, $1)") init(role: ButtonRole?, action: () -> Void, @ViewBuilder label: () -> Content)
}
@node struct Toggle: View {
    init(_ title: String, isOn: Binding<Bool>)
    @code("Node.of(\"ToggleisOn\", Node.of(\"LabelsystemImage\", $0, $1), $2)") init(_ title: String, systemImage: String, isOn: Binding<Bool>)
    @code("Node.of(\"ToggleisOn\", $1, $0)") init(isOn: Binding<Bool>, @ViewBuilder label: () -> Content)
}
@node struct Slider: View {
    @code("Node.of(\"Slider\", $0, SwiftRange.closed(0.0, 1.0), null)") init(value: Binding<Double>)
    @code("Node.of(\"Slider\", $0, $1, null)") init(value: Binding<Double>, in range: ClosedRange<Double>)
    @code("Node.of(\"Slider\", $0, $1, $2)") init(value: Binding<Double>, in range: ClosedRange<Double>, step: Double)
    @code("Node.of(\"Slider\", $0, $1, null, $2)") init(value: Binding<Double>, in range: ClosedRange<Double>, onEditingChanged: (Bool) -> Void)
}
@node struct Stepper: View {
    @code("Node.of(\"Stepper\", $0, $1, null, 1L)") init(_ title: String, value: Binding<Int>)
    @code("Node.of(\"Stepper\", $0, $1, $2, 1L)") init(_ title: String, value: Binding<Int>, in range: ClosedRange<Int>)
    @code("Node.of(\"Stepper\", $0, $1, $2, $3)") init(_ title: String, value: Binding<Int>, in range: ClosedRange<Int>, step: Int)
}
@node struct TextField: View {
    @code("Node.of(\"TextField\", $0, $1, false)") init(_ title: String, text: Binding<String>)
}
@node struct SecureField: View {
    @code("Node.of(\"TextField\", $0, $1, true)") init(_ title: String, text: Binding<String>)
}
@node struct Picker: View {
    @code("Node.of(\"Picker\", $0, $1, $2)") init<V>(_ title: String, selection: Binding<V>, @ViewBuilder content: () -> Content)
}
@node struct ProgressView: View {
    @code("Node.of(\"ProgressView\", null, null, 1.0)") init()
    @code("Node.of(\"ProgressView\", $0, null, 1.0)") init(_ title: String)
    @code("Node.of(\"ProgressView\", null, $0, $1)") init(value: Double, total: Double = 1.0)
}
@node struct Link: View { init(_ title: String, destination: String) }
@node struct Spacer: View { init(minLength: Double? = nil) }
@node struct Divider: View { init() }
@node struct EmptyView: View { init() }
@node struct AsyncImage: View {
    @code("Node.of(\"AsyncImage\", $0)") init(url: String?)
}
@node struct VStack: View {
    @code("Node.of(\"VStack\", $0, $1, $2)") init(alignment: HorizontalAlignment = .center, spacing: Double? = nil, @ViewBuilder content: () -> Content)
}
@node struct HStack: View {
    @code("Node.of(\"HStack\", $0, $1, $2)") init(alignment: VerticalAlignment = .center, spacing: Double? = nil, @ViewBuilder content: () -> Content)
}
@node struct ZStack: View {
    @code("Node.of(\"ZStack\", $0, $1)") init(alignment: Alignment = .center, @ViewBuilder content: () -> Content)
}
@node struct LazyVStack: View {
    @code("Node.of(\"LazyVStack\", $0, $1, $2)") init(alignment: HorizontalAlignment = .center, spacing: Double? = nil, @ViewBuilder content: () -> Content)
}
@node struct LazyHStack: View {
    @code("Node.of(\"HStack\", $0, $1, $2)") init(alignment: VerticalAlignment = .center, spacing: Double? = nil, @ViewBuilder content: () -> Content)
}
@node struct GridItem {
    @code("Node.of(\"GridItem\", $0)") init(_ size: GridSize = .flexible())
}
@node struct GridSize {
    @code("Node.of(\"flexible\")") static func flexible() -> GridSize
    @code("Node.of(\"fixed\", $0)") static func fixed(_ v: Double) -> GridSize
    @code("Node.of(\"adaptive\", $0)") static func adaptive(minimum: Double) -> GridSize
}
@node struct LazyVGrid: View {
    @code("Node.of(\"Grid\", $0, $1, $2)") init(columns: [GridItem], spacing: Double? = nil, @ViewBuilder content: () -> Content)
}
@node struct ScrollView: View {
    @code("Node.of(\"ScrollView\", $0, $2, $1)") init(_ axis: Axis = .vertical, showsIndicators: Bool = true, @ViewBuilder content: () -> Content)
}
@node struct List: View {
    @code("Node.of(\"List\", $0)") init(@ViewBuilder content: () -> Content)
    @code("Node.of(\"List\", Node.each($0, $1))") init<E>(_ all: Seq<E>, @ViewBuilder rowContent: (E) -> Content) where E: Identifiable
    @code("Node.of(\"List\", Node.each($0, $1, $2))") init<E, I>(_ all: Seq<E>, id: (E) -> I, @ViewBuilder rowContent: (E) -> Content)
}
@node struct Form: View { @code("Node.of(\"List\", $0)") init(@ViewBuilder content: () -> Content) }
@node struct Section: View {
    @code("Node.of(\"Section\", null, $0, null)") init(@ViewBuilder content: () -> Content)
    @code("Node.of(\"Section\", $0, $1, null)") init(_ title: String, @ViewBuilder content: () -> Content)
    @code("Node.of(\"Section\", $1, $0, null)") init(@ViewBuilder content: () -> Content, @ViewBuilder header: () -> Content)
    @code("Node.of(\"Section\", null, $0, $1)") init(@ViewBuilder content: () -> Content, @ViewBuilder footer: () -> Content)
    @code("Node.of(\"Section\", $1, $0, $2)") init(@ViewBuilder content: () -> Content, @ViewBuilder header: () -> Content, @ViewBuilder footer: () -> Content)
}
@node struct ForEach: View {
    @code("Node.each($0, $1)") init<E>(_ all: Seq<E>, @ViewBuilder content: (E) -> Content) where E: Identifiable
    @code("Node.each($0, e -> e, $1)") init(_ all: Range<Int>, @ViewBuilder content: (Int) -> Content)
    @code("Node.each($0, $1, $2)") init<E, I>(_ all: Seq<E>, id: (E) -> I, @ViewBuilder content: (E) -> Content)
    @mod func onDelete(perform f: (IndexSet) -> Void) -> ForEach
    @mod func onMove(perform f: (IndexSet, Int) -> Void) -> ForEach
}
@node struct Group: View { @code("Views.of($0)") init(@ViewBuilder content: () -> Content) }
@node struct NavigationStack: View { @code("Node.of(\"NavigationStack\", $0)") init(@ViewBuilder content: () -> Content) }
@node struct NavigationView: View { @code("Node.of(\"NavigationStack\", $0)") init(@ViewBuilder content: () -> Content) }
@node struct NavigationLink: View {
    @code("Node.of(\"NavigationLink\", $0, $1)") init(_ title: String, @ViewBuilder destination: () -> Content)
    @code("Node.of(\"NavigationLink\", $1, $0)") init(@ViewBuilder destination: () -> Content, @ViewBuilder label: () -> Content)
    @code("Node.of(\"NavigationLink\", $1, (Content0) b$ -> b$.add(0, $0))") init(destination: View, @ViewBuilder label: () -> Content)
}
@node struct TabView: View {
    @code("Node.of(\"TabView\", null, $0)") init(@ViewBuilder content: () -> Content)
    @code("Node.of(\"TabView\", $0, $1)") init<V>(selection: Binding<V>, @ViewBuilder content: () -> Content)
}
@node struct Menu: View {
    @code("Node.of(\"Menu\", $0, $1)") init(_ title: String, @ViewBuilder content: () -> Content)
    @code("Node.of(\"Menu\", $1, $0)") init(@ViewBuilder content: () -> Content, @ViewBuilder label: () -> Content)
}
/// How high a sheet stands.
@node struct PresentationDetent: Hashable {
    @code("Node.of(\"detent\", 0.52)") static var medium: PresentationDetent { get }
    @code("Node.of(\"detent\", 1.0)") static var large: PresentationDetent { get }
    @code("Node.of(\"detent\", $0)") static func fraction(_ part: Double) -> PresentationDetent
    @code("Node.of(\"detentheight\", $0)") static func height(_ points: Double) -> PresentationDetent
}
@node struct DisclosureGroup: View { init(_ title: String, @ViewBuilder content: () -> Content) }
@java("ScrollViewProxy", "ScrollViewProxy") class ScrollViewProxy {
    @code("$self.go($0, $1)") func scrollTo(_ id: AnyHashable, anchor: UnitPoint? = nil)
}
@node struct ScrollViewReader: View { init(@ViewBuilder content: (ScrollViewProxy) -> Content) }
@java("TimelineContext", "TimelineContext") struct TimelineContext { @code("$self.date") var date: Date { get } }
@java("double", "Double") struct Date: Hashable { @code("$self") var timeIntervalSinceReferenceDate: Double { get } }
@node struct TimelineSchedule {
    @code("Node.of(\"schedule\", 0.0, false)") static var animation: TimelineSchedule { get }
    @code("Node.of(\"schedule\", $0, $1)") static func animation(minimumInterval: Double, paused: Bool = false) -> TimelineSchedule
}
@node struct TimelineView: View { @code("Node.of(\"TimelineView\", $1, $0)") init(_ schedule: TimelineSchedule, @ViewBuilder content: (TimelineContext) -> Content) }
@node struct GeometryReader: View { init(@ViewBuilder content: (GeometryProxy) -> Content) }
@java("String", "String") @words struct ToolbarItemPlacement: Hashable {
    static var topBarLeading: ToolbarItemPlacement { get }
    static var topBarTrailing: ToolbarItemPlacement { get }
    static var navigationBarLeading: ToolbarItemPlacement { get }
    static var navigationBarTrailing: ToolbarItemPlacement { get }
    static var bottomBar: ToolbarItemPlacement { get }
    static var principal: ToolbarItemPlacement { get }
    static var primaryAction: ToolbarItemPlacement { get }
    static var cancellationAction: ToolbarItemPlacement { get }
    static var confirmationAction: ToolbarItemPlacement { get }
}
@node struct ToolbarItem: View {
    @code("Node.of(\"ToolbarItem\", $0, $1)") init(placement: ToolbarItemPlacement = .primaryAction, @ViewBuilder content: () -> Content)
}

// Shapes

@java("Node", "Node") protocol Shape: View {
    @mod func fill(_ style: ShapeStyle) -> some View
    @mod func stroke(_ style: ShapeStyle, lineWidth: Double = 1) -> some View
    @mod func strokeBorder(_ style: ShapeStyle, lineWidth: Double = 1) -> some View
    @mod func trim(from a: Double, to b: Double) -> Shape
}
@node struct Rectangle: Shape { init() }
@node struct Circle: Shape { init() }
@node struct Capsule: Shape { init() }
@node struct Ellipse: Shape { init() }
@node struct RoundedRectangle: Shape {
    @code("Node.of(\"RoundedRectangle\", $0)") init(cornerRadius: Double)
    @code("Node.of(\"RoundedRectangle\", $0)") init(cornerRadius: Double, style: RoundedCornerStyle)
}
@java("String", "String") @words struct RoundedCornerStyle: Hashable { static var continuous: RoundedCornerStyle { get } }

// Styles

@java("Object", "Object") protocol ButtonStyle {
    typealias Configuration = ButtonStyleConfiguration
    func makeBody(configuration: ButtonStyleConfiguration) -> View
    @code("\"bordered\"") static var bordered: ButtonStyle { get }
    @code("\"borderedProminent\"") static var borderedProminent: ButtonStyle { get }
    @code("\"plain\"") static var plain: ButtonStyle { get }
    @code("\"borderless\"") static var borderless: ButtonStyle { get }
    @code("\"automatic\"") static var automatic: ButtonStyle { get }
    @code("\"glass\"") static var glass: ButtonStyle { get }
}
@java("ButtonStyleConfiguration", "ButtonStyleConfiguration") struct ButtonStyleConfiguration {
    @code("$self.label") var label: View { get }
    @code("$self.isPressed") var isPressed: Bool { get }
}
@java("ViewModifier", "ViewModifier") protocol ViewModifier { typealias Content = View }
@java("String", "String") @words struct ListStyle: Hashable {
    static var plain: ListStyle { get }
    static var insetGrouped: ListStyle { get }
    static var grouped: ListStyle { get }
    static var inset: ListStyle { get }
    static var sidebar: ListStyle { get }
}
@java("String", "String") @words struct PickerStyle: Hashable {
    static var segmented: PickerStyle { get }
    static var menu: PickerStyle { get }
    static var inline: PickerStyle { get }
    static var wheel: PickerStyle { get }
}
@java("String", "String") @words struct ScrollBounceBehavior: Hashable {
    static var automatic: ScrollBounceBehavior { get }
    static var always: ScrollBounceBehavior { get }
    static var basedOnSize: ScrollBounceBehavior { get }
}
@java("String", "String") @words struct TextFieldStyle: Hashable {
    static var roundedBorder: TextFieldStyle { get }
    static var plain: TextFieldStyle { get }
}
@java("String", "String") @words struct ProgressViewStyle: Hashable {
    static var linear: ProgressViewStyle { get }
    static var circular: ProgressViewStyle { get }
}
@java("String", "String") @words struct TitleDisplayMode: Hashable {
    static var inline: TitleDisplayMode { get }
    static var large: TitleDisplayMode { get }
    static var automatic: TitleDisplayMode { get }
}
@java("String", "String") @words struct ContentMode: Hashable {
    static var fit: ContentMode { get }
    static var fill: ContentMode { get }
}
@java("String", "String") @words struct ImageScale: Hashable {
    static var small: ImageScale { get }
    static var medium: ImageScale { get }
    static var large: ImageScale { get }
}
@java("String", "String") @words struct Visibility: Hashable {
    static var visible: Visibility { get }
    static var hidden: Visibility { get }
    static var automatic: Visibility { get }
}

extension View {
    @mod func font(_ f: Font?) -> some View
    @mod func fontWeight(_ w: FontWeight?) -> some View
    @code("Node.mod($self, \"fontWeight\", \"bold\")") func bold() -> some View
    @mod func italic() -> some View
    @mod func underline() -> some View
    @mod func strikethrough(_ on: Bool = true) -> some View
    @mod func monospacedDigit() -> some View
    @mod func foregroundStyle(_ s: ShapeStyle) -> some View
    @code("Node.mod($self, \"foregroundStyle\", $0)") func foregroundColor(_ s: Color?) -> some View
    @mod func tint(_ c: Color?) -> some View
    @mod func multilineTextAlignment(_ a: TextAlignment) -> some View
    @mod func lineLimit(_ n: Int?) -> some View
    @mod func lineSpacing(_ v: Double) -> some View
    @mod func imageScale(_ s: ImageScale) -> some View
    @code("Node.mod($self, \"padding\", \"all\", null)") func padding() -> some View
    @code("Node.mod($self, \"padding\", \"all\", $0)") func padding(_ v: Double) -> some View
    @code("Node.mod($self, \"padding\", $0, $1)") func padding(_ e: Edges, _ v: Double? = nil) -> some View
    @mod func frame(width: Double? = nil, height: Double? = nil, alignment: Alignment = .center) -> some View
    @mod func frame(minWidth: Double? = nil, maxWidth: Double? = nil, minHeight: Double? = nil, maxHeight: Double? = nil, alignment: Alignment = .center) -> some View
    @code("Node.mod($self, \"background\", $0, null)") func background(_ s: ShapeStyle) -> some View
    @code("Node.mod($self, \"background\", $0, $1)") func background(_ s: ShapeStyle, in shape: Shape) -> some View
    @code("Node.mod($self, \"backgroundView\", $0)") func background(@ViewBuilder content: () -> Content) -> some View
    @code("Node.mod($self, \"overlay\", $0, $1)") func overlay(alignment: Alignment = .center, @ViewBuilder content: () -> Content) -> some View
    @code("Node.mod($self, \"overlay\", \"center\", (Content0) b$ -> b$.add(0, $0))") func overlay(_ v: View) -> some View
    @code("Node.mod($self, \"clipShape\", Node.of(\"RoundedRectangle\", $0))") func cornerRadius(_ r: Double) -> some View
    @mod func clipShape(_ s: Shape) -> some View
    @code("Node.mod($self, \"clipShape\", Node.of(\"Rectangle\"))") func clipped() -> some View
    @mod func contentShape(_ s: Shape) -> some View
    @code("Node.mod($self, \"shadow\", Node.color(\"shadow\"), $0, 0.0, 0.0)") func shadow(radius: Double) -> some View
    @code("Node.mod($self, \"shadow\", $0, $1, $2, $3)") func shadow(color: Color = .black, radius: Double, x: Double = 0, y: Double = 0) -> some View
    @mod func opacity(_ v: Double) -> some View
    @code("Node.mod($self, \"offset\", $0, $1)") func offset(x: Double = 0, y: Double = 0) -> some View
    @code("Node.mod($self, \"offset\", $0.width, $0.height)") func offset(_ s: CGSize) -> some View
    @code("Node.mod($self, \"scaleEffect\", $0, $1)") func scaleEffect(_ v: Double, anchor: UnitPoint = .center) -> some View
    @code("Node.mod($self, \"rotationEffect\", $0, $1)") func rotationEffect(_ a: Angle, anchor: UnitPoint = .center) -> some View
    @mod func blur(radius: Double) -> some View
    @mod func saturation(_ v: Double) -> some View
    @mod func brightness(_ v: Double) -> some View
    @code("Node.mod($self, \"glass\", $0, null)") func glassEffect(_ g: Glass = .regular) -> some View
    @code("Node.mod($self, \"glass\", $0, $1)") func glassEffect(_ g: Glass, in shape: Shape) -> some View
    @code("Node.mod($self, \"gesture\", $0)") func gesture(_ g: DragGesture) -> some View
    @code("Node.mod($self, \"gesture\", $0, true)") func highPriorityGesture(_ g: DragGesture) -> some View
    @mod func layoutPriority(_ v: Double) -> some View
    @mod func transition(_ t: Transition) -> some View
    @mod func zIndex(_ v: Double) -> some View
    @mod func aspectRatio(_ r: Double? = nil, contentMode: ContentMode) -> some View
    @code("Node.mod($self, \"aspectRatiocontentMode\", null, \"fit\")") func scaledToFit() -> some View
    @code("Node.mod($self, \"aspectRatiocontentMode\", null, \"fill\")") func scaledToFill() -> some View
    @mod func fixedSize() -> some View
    @mod func disabled(_ off: Bool) -> some View
    @mod func hidden() -> some View
    @mod func labelsHidden() -> some View
    @mod func sliderThumbVisibility(_ v: Visibility) -> some View
    @mod func id(_ v: AnyHashable) -> some View
    @mod func tag(_ v: AnyHashable) -> some View
    @mod func badge(_ n: Int) -> some View
    @mod func animation(_ a: Animation?, value: AnyHashable) -> some View
    @mod func onAppear(perform f: () -> Void) -> some View
    @mod func onDisappear(perform f: () -> Void) -> some View
    @code("Node.mod($self, \"task\", $0)") func task(_ f: () throws -> Void) -> some View
    @code("Node.mod($self, \"onTapGesture\", $0)") func onTapGesture(perform f: () -> Void) -> some View
    @code("Node.mod($self, \"onLongPressGesture\", $0)") func onLongPressGesture(perform f: () -> Void) -> some View
    @code("Node.mod($self, \"onChange\", $0, Node.change($1))") func onChange<V>(of v: V, _ f: (V, V) -> Void) -> some View where V: Equatable
    @code("Node.mod($self, \"onChange\", $0, Node.change($1))") func onChange<V>(of v: V, _ f: () -> Void) -> some View where V: Equatable
    @mod func navigationTitle(_ t: String) -> some View
    @mod func navigationBarTitleDisplayMode(_ m: TitleDisplayMode) -> some View
    @mod func toolbar(@ViewBuilder content: () -> Content) -> some View
    @mod func tabItem(@ViewBuilder label: () -> Content) -> some View
    @code("Node.mod($self, \"sheet\", $0, $1)") func sheet(isPresented: Binding<Bool>, @ViewBuilder content: () -> Content) -> some View
    @code("Node.mod($self, \"cover\", $0, $1)") func fullScreenCover(isPresented: Binding<Bool>, @ViewBuilder content: () -> Content) -> some View
    @code("Node.mod($self, \"accessory\", $0)") func tabViewBottomAccessory(@ViewBuilder content: () -> Content) -> some View
    @code("Node.mod($self, \"alert\", $0, $1, $2, null)") func alert(_ title: String, isPresented: Binding<Bool>, @ViewBuilder actions: () -> Content) -> some View
    @code("Node.mod($self, \"alert\", $0, $1, $2, $3)") func alert(_ title: String, isPresented: Binding<Bool>, @ViewBuilder actions: () -> Content, @ViewBuilder message: () -> Content) -> some View
    @code("Node.mod($self, \"dialog\", $0, $1, $3, null, $2)") func confirmationDialog(_ title: String, isPresented: Binding<Bool>, titleVisibility: Visibility = .automatic, @ViewBuilder actions: () -> Content) -> some View
    @code("Node.mod($self, \"dialog\", $0, $1, $3, $4, $2)") func confirmationDialog(_ title: String, isPresented: Binding<Bool>, titleVisibility: Visibility = .automatic, @ViewBuilder actions: () -> Content, @ViewBuilder message: () -> Content) -> some View
    @mod func presentationDetents(_ d: [PresentationDetent]) -> some View
    @mod func presentationDragIndicator(_ v: Visibility) -> some View
    @code("Node.mod($self, \"refreshable\", $0)") func refreshable(action: () throws -> Void) -> some View
    @mod func searchable(text: Binding<String>, prompt: String = "") -> some View
    @code("Node.mod($self, \"swipeActions\", $0)") func swipeActions(@ViewBuilder content: () -> Content) -> some View
    @mod func contextMenu(@ViewBuilder menuItems: () -> Content) -> some View
    @mod func listStyle(_ s: ListStyle) -> some View
    @mod func scrollBounceBehavior(_ b: ScrollBounceBehavior) -> some View
    @mod func onSubmit(_ action: () -> Void) -> some View
    @mod func scrollContentBackground(_ v: Visibility) -> some View
    @mod func listRowBackground(_ c: Color?) -> some View
    @mod func listRowSeparator(_ v: Visibility) -> some View
    @mod func buttonStyle(_ s: ButtonStyle) -> some View
    @mod func pickerStyle(_ s: PickerStyle) -> some View
    @mod func textFieldStyle(_ s: TextFieldStyle) -> some View
    @mod func progressViewStyle(_ s: ProgressViewStyle) -> some View
    @mod func modifier(_ m: ViewModifier) -> some View
    @mod func environmentObject(_ o: AnyObject) -> some View
    @mod func preferredColorScheme(_ s: ColorScheme?) -> some View
    @mod func ignoresSafeArea() -> some View
    @mod func accessibilityLabel(_ t: String) -> some View
}
