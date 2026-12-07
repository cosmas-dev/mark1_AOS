// P0 reference for the manual registration step. Status comes from server reproduction.
const webValue = new Map([
  ["NEGATIVE", "Negative"],
  ["INDETERMINATE", "Review"],
  ["POSITIVE", "Positive"],
  ["POSITIVE_GE_2X", "Positive"],
  ["INVALID", "Invalid"],
]);

// Logical lane IDs in the contract fixture. Physical cartridge orientation is pending.
const panel = new Map([
  ["L1", { analyte: "THC", field: "thc" }],
  ["L2", { analyte: "FYL", field: "fentanyl" }],
]);

export function projectRegistration(readingStatus, result) {
  if (readingStatus !== "SERVER_CONFIRMED" || result?.record !== "dfree.rvlm.result/1" ||
      typeof result.record_ref !== "string" || !result.record_ref.trim() ||
      result.cartridge?.panel_id !== "THC-FYL-2" || !Array.isArray(result.lanes) ||
      result.lanes.length !== panel.size) return null;

  const fields = {};
  for (const lane of result.lanes) {
    const slot = panel.get(lane?.lane);
    if (!slot || slot.analyte !== lane.analyte || !webValue.has(lane.band) ||
        Object.hasOwn(fields, slot.field)) return null;
    fields[slot.field] = webValue.get(lane.band);
  }
  return fields;
}
