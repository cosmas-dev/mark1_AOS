import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import test from "node:test";
import { projectRegistration } from "./registration.mjs";

const path = new URL("../../fixtures/reading-v1/", import.meta.url);
const bytes = name => readFileSync(new URL(name, path));
const fixture = name => JSON.parse(bytes(name));
const sha = name => createHash("sha256").update(bytes(name)).digest("hex");
const result = fixture("result.json");
const baseline = fixture("baseline.json");
const status = "SERVER_CONFIRMED";

test("both analytes project independently for all 25 band pairs in either lane order", () => {
  assert.equal(Object.keys(baseline.web_values).length, 5);
  for (const [thc, top] of Object.entries(baseline.web_values)) {
    for (const [fyl, bottom] of Object.entries(baseline.web_values)) {
      const variant = structuredClone(result);
      variant.lanes[0].band = thc;
      variant.lanes[1].band = fyl;
      for (const lanes of [variant.lanes, [...variant.lanes].reverse()]) {
        const reading = { ...variant, lanes };
        const before = JSON.stringify(reading);
        assert.deepEqual(projectRegistration(status, reading), { thc: top, fentanyl: bottom });
        assert.equal(JSON.stringify(reading), before);
      }
    }
  }
});

test("review workflow and missing measurements cannot supply registration values", () => {
  for (const state of [null, "LOCAL_PROVISIONAL", "REPRODUCTION_PENDING", "REVIEW_REQUIRED", "COMPLETE"]) {
    assert.equal(projectRegistration(state, result), null);
  }
  const [a,b] = result.lanes;
  for (const lanes of [null, [], [a], [b,b], [a,a,b], [a,null], [a,{...b, analyte:"THC"}],
                       [a,{...b, band:null}], [a,{...b, lane:"left"}], [a,{...b, band:"UNKNOWN"}]]) {
    assert.equal(projectRegistration(status, {...result, lanes}), null);
  }
  assert.equal(projectRegistration(status, {...result, record:"dfree.rvlm.result/2"}), null);
  assert.equal(projectRegistration(status, {...result, cartridge:{panel_id:"UNKNOWN"}}), null);
  assert.equal(projectRegistration(status, {tDetected:true}), null);
  assert.equal(projectRegistration(status, {...result, record_ref:null}), null);
});

test("panel, policy, evidence and explanation refer to the same versioned reading", () => {
  const explanation = fixture("explain.json");
  assert.equal(explanation.schema, "dfree.rvlm.explain/1");
  assert.equal(result.image_sha256, sha("source.png"));
  assert.equal(result.cartridge.panel_id, baseline.panel_id);
  const policies = baseline.policies.filter(p => p.policy_ver === result.policy_ver);
  assert.equal(policies.length, 1);
  const [policy] = policies;
  assert.equal(policy.lot, result.cartridge.lot);
  assert.equal(policy.cal_ver, result.cartridge.cal_ver);
  assert.equal(policy.display, "BAND_ONLY");
  assert.equal(baseline.policies.find(p => p.market === "KR").display, "INTERVAL");
  assert.deepEqual(Object.keys(explanation).sort(),
    ["schema","validity","qc_codes","lanes","action","rationale_codes"].sort());
  assert.deepEqual(result.lanes.map(l => l.analyte).sort(), [...policy.analytes].sort());
  assert.deepEqual(explanation.lanes.map(l => l.lane).sort(), Object.keys(baseline.lane_map).sort());
  for (const item of explanation.lanes) {
    assert.deepEqual(Object.keys(item).sort(), ["analyte","band_ref","evidence","lane","note_code"]);
    const lane = result.lanes.find(l => l.lane === item.lane);
    assert.equal(lane.analyte, baseline.lane_map[item.lane]);
    assert.equal(item.analyte, lane.analyte);
    assert.equal(item.band_ref, `H.${lane.lane}.band`);
    assert.deepEqual(item.evidence, [`S.${lane.lane}.C`, `S.${lane.lane}.T`]);
    for (const ref of item.evidence) {
      const [x,y,w,h] = result.evidence.spots[ref];
      assert.ok([x,y,w,h].every(Number.isInteger) && x >= 0 && y >= 0 && w > 0 && h > 0 &&
        x + w <= bytes("source.png").readUInt32BE(16) && y + h <= bytes("source.png").readUInt32BE(20));
    }
    assert.ok(lane.tc.p05 <= lane.tc.p50 && lane.tc.p50 <= lane.tc.p95);
    assert.equal(lane.cutoff_regime, policy.cutoff_regime);
    assert.equal(lane.cutoff_ngml, policy.cutoff_ngml);
  }
});

test("personal opinion uses the confirmed record, rule codes and citations", () => {
  const input = fixture("opinion-input.json");
  const output = fixture("opinion.json");
  const final = fixture("opinion-result.json");
  assert.equal(input.reading_status, status);
  assert.equal(output.schema, "dfree.opinion/1");
  assert.equal(final.record, "dfree.opinion.result/1");
  assert.equal(final.input_sha256, sha("opinion-input.json"));
  for (const item of [input, output, final]) assert.equal(item.record_ref, result.record_ref);
  for (const item of [output, final]) assert.deepEqual(item.history, input.history);
  assert.deepEqual(output.actions.map(a => a.code), input.action_codes);
  assert.deepEqual(final.actions, input.action_codes);
  for (const action of output.actions) {
    assert.ok(action.cite.length && action.cite.every(c => input.approved_citations.includes(c)));
  }
  for (const obj of [input, output]) assert.doesNotMatch(JSON.stringify(obj), /county|region|outlook/i);
  assert.ok(final.region_card.outlook_ver);
  for (const key of ["opinion_ver", "corpus_ver", "rule_ver"]) assert.ok(final[key]);
});
