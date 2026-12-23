import SwiftUI

@main
struct ToyotaLexusWidgetApp: App {
    @StateObject private var viewModel = AppViewModel()

    var body: some Scene {
        WindowGroup {
            MainTabView(viewModel: viewModel)
                .preferredColorScheme(viewModel.preferredColorScheme)
                .task {
                    await viewModel.onLaunch()
                }
        }
    }
}
