import SwiftUI

@main
struct OpenlaneApp: App {
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // Start loading servers and the VPN profile while the intro plays.
        _ = VPNController.shared
        Task { @MainActor in
            await ServerRepository.shared.refreshIfStale()
            await ProtonServers.shared.refreshIfStale()
        }
    }

    var body: some Scene {
        WindowGroup {
            RootView()
        }
        .onChange(of: scenePhase) { phase in
            if phase == .active {
                Task { @MainActor in await ServerRepository.shared.refreshIfStale() }
            }
        }
    }
}
