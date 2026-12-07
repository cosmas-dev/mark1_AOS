import Foundation
import CryptoKit
import TensorFlowLiteC

/// Runs the frozen float32 laboratory graph on packed, little-endian input tensors.
final class OpticalHead {
    enum Failure: Error { case model, signature, shape, inference }
    private let interpreter: OpaquePointer
    private let model: OpaquePointer
    private let indices: [Int32]
    static let sizes = [448 * 448, 4 * 224 * 224, 4]

    init(modelURL: URL, sha256: String) throws {
        let bytes = try Data(contentsOf: modelURL)
        guard SHA256.hash(data: bytes).map({ String(format: "%02x", $0) }).joined() == sha256,
              let m = TfLiteModelCreateFromFile(modelURL.path) else { throw Failure.model }
        guard let options = TfLiteInterpreterOptionsCreate() else { TfLiteModelDelete(m); throw Failure.model }
        TfLiteInterpreterOptionsSetNumThreads(options, 1)
        defer { TfLiteInterpreterOptionsDelete(options) }
        guard let i = TfLiteInterpreterCreate(m, options) else { TfLiteModelDelete(m); throw Failure.model }
        do {
            guard TfLiteInterpreterAllocateTensors(i) == kTfLiteOk,
                  TfLiteInterpreterGetInputTensorCount(i) == 3,
                  TfLiteInterpreterGetOutputTensorCount(i) == 1 else { throw Failure.signature }
            let shapes: [[Int32]] = [[1,448,448,1],[4,224,224,1],[2,2]]
            let discovered = try (0..<Int32(3)).map { index -> [Int32] in
                guard let t = TfLiteInterpreterGetInputTensor(i, index),
                      TfLiteTensorType(t) == kTfLiteFloat32 else { throw Failure.signature }
                return (0..<TfLiteTensorNumDims(t)).map { TfLiteTensorDim(t, $0) }
            }
            indices = try shapes.map { shape in
                guard let index = discovered.firstIndex(of: shape) else { throw Failure.shape }
                return Int32(index)
            }
            guard let out = TfLiteInterpreterGetOutputTensor(i,0), TfLiteTensorType(out) == kTfLiteFloat32,
                  TfLiteTensorNumDims(out) == 2, TfLiteTensorDim(out,0) == 2, TfLiteTensorDim(out,1) == 4
            else { throw Failure.shape }
        } catch {
            TfLiteInterpreterDelete(i)
            TfLiteModelDelete(m)
            throw error
        }
        model = m
        interpreter = i
    }

    deinit {
        TfLiteInterpreterDelete(interpreter)
        TfLiteModelDelete(model)
    }

    func run(window: Data, tiles: Data, optical: Data) throws -> [Float] {
        for (slot, data) in [window,tiles,optical].enumerated() {
            guard data.count == Self.sizes[slot] * MemoryLayout<Float>.size,
                  let target = TfLiteInterpreterGetInputTensor(interpreter,indices[slot]) else { throw Failure.shape }
            let status = data.withUnsafeBytes { TfLiteTensorCopyFromBuffer(target,$0.baseAddress,$0.count) }
            guard status == kTfLiteOk else { throw Failure.inference }
        }
        guard TfLiteInterpreterInvoke(interpreter) == kTfLiteOk,
              let output = TfLiteInterpreterGetOutputTensor(interpreter,0) else { throw Failure.inference }
        var values = [Float](repeating: 0, count: 8)
        let status = values.withUnsafeMutableBytes { TfLiteTensorCopyToBuffer(output,$0.baseAddress,$0.count) }
        guard status == kTfLiteOk, values.allSatisfy({ $0.isFinite }) else { throw Failure.inference }
        for i in [0,4] {
            guard 0 <= values[i], values[i] <= values[i+1], values[i+1] <= values[i+2],
                  (0...1).contains(values[i+3]) else { throw Failure.inference }
        }
        return values
    }
}
