import SwiftUI

@main
struct SkayberLauncherApp: App {
    var body: some Scene {
        WindowGroup {
            LauncherHomeView()
                .preferredColorScheme(.dark)
        }
    }
}
