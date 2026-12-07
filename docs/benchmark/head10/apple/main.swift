import Foundation

struct Cases: Decodable {
    struct Item: Decodable { let id: String, split: String, expected: [[Float]], qc: [String?], bins: [String] }
    let model_sha256: String
    let cases: [Item]
}

func compare() throws {
    guard CommandLine.arguments.count == 3 else { throw OpticalHead.Failure.signature }
    let assets = URL(fileURLWithPath: CommandLine.arguments[1])
    let inputs = URL(fileURLWithPath: CommandLine.arguments[2])
    let fixture = try JSONDecoder().decode(Cases.self,from: Data(contentsOf: assets.appendingPathComponent("golden.json")))
    let head = try OpticalHead(modelURL: assets.appendingPathComponent("synthetic-head.tflite"),sha256: fixture.model_sha256)
    var count = 0
    var maxError: Float = 0
    for item in fixture.cases where item.split == "test" {
        let data = try Data(contentsOf: inputs.appendingPathComponent(item.id + ".bin"))
        let w = OpticalHead.sizes[0]*4, t = OpticalHead.sizes[1]*4
        guard data.count == w+t+16 else { throw OpticalHead.Failure.shape }
        let result = try head.run(window: data.subdata(in: 0..<w),tiles: data.subdata(in: w..<w+t),
                                  optical: data.subdata(in: w+t..<data.count))
        let both = result[3] >= 0.5 && result[7] >= 0.5
        for i in 0..<2 {
            let score = result[4*i+3], median = result[4*i+1]
            let qc: String? = both ? "INV-C-ALL" : (score >= 0.5 ? "INV-C1" : nil)
            let bin = qc != nil ? "INVALID" : (median < 0.25 ? "LOW" : (median < 0.75 ? "MID" : "HIGH"))
            guard qc == item.qc[i], bin == item.bins[i] else { throw OpticalHead.Failure.inference }
            for k in 0..<4 { maxError = max(maxError,abs(result[4*i+k]-item.expected[i][k])) }
        }
        count += 1
    }
    guard count == 50, maxError <= 1e-4 else { throw OpticalHead.Failure.inference }
    print("images=\(count) lanes=\(2*count) max_abs=\(maxError) codes_and_bins=matched")
}

try compare()
