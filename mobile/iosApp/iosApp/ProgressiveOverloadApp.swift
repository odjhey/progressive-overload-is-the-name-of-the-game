import Shared
import SwiftUI

private struct TrainingLog: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

@main
struct ProgressiveOverloadApp: App {
    var body: some Scene {
        WindowGroup {
            TrainingLog()
                .ignoresSafeArea()
                .preferredColorScheme(.light)
        }
    }
}
