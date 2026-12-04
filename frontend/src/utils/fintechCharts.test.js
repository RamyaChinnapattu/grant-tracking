import test from "node:test";
import assert from "node:assert/strict";
import {
  buildDonutSlices,
  buildSeriesChartGeometry,
  clampPercent,
} from "./fintechCharts.js";

test("buildDonutSlices ignores zero/negative values and builds cumulative offsets", () => {
  const result = buildDonutSlices(
    [
      { label: "Approved", value: 6, color: "#16A879" },
      { label: "Rejected", value: 0, color: "#E1495B" },
      { label: "Pending", value: 4, color: "#3478F6" },
    ],
    50
  );

  assert.equal(result.total, 10);
  assert.equal(result.slices.length, 2);
  assert.equal(result.slices[0].label, "Approved");
  assert.equal(result.slices[0].percentage, 60);
  assert.equal(result.slices[0].dashOffset, 0);
  assert.equal(result.slices[1].label, "Pending");
  assert.equal(result.slices[1].percentage, 40);
  assert.ok(result.slices[1].dashOffset < 0);
});

test("buildDonutSlices returns empty slice array when total is zero", () => {
  const result = buildDonutSlices([
    { label: "Empty A", value: 0 },
    { label: "Empty B", value: -5 },
  ]);

  assert.equal(result.total, 0);
  assert.deepEqual(result.slices, []);
});

test("clampPercent bounds percentages cleanly between 0 and 100", () => {
  assert.equal(clampPercent(50, 200), 25);
  assert.equal(clampPercent(250, 200), 100);
  assert.equal(clampPercent(-10, 100), 0);
  assert.equal(clampPercent(10, 0), 0);
});

test("buildSeriesChartGeometry computes bars, polyline, area, and handles all-zero months", () => {
  const zeroYear = [
    { label: "Jan", count: 0 },
    { label: "Feb", count: 0 },
    { label: "Mar", count: 0 },
  ];
  const zeroGeo = buildSeriesChartGeometry(zeroYear);
  assert.equal(zeroGeo.bars.length, 3);
  assert.equal(zeroGeo.rawMax, 0);
  assert.equal(zeroGeo.yMax, 4);
  assert.equal(zeroGeo.bars[0].barH, 0);

  const populated = [
    { label: "Jan", count: 2 },
    { label: "Feb", count: 8 },
  ];
  const popGeo = buildSeriesChartGeometry(populated);
  assert.equal(popGeo.rawMax, 8);
  assert.ok(popGeo.bars[1].barH > popGeo.bars[0].barH);
  assert.ok(popGeo.polylinePoints.includes(","));
  assert.ok(popGeo.areaPath.startsWith("M "));
});
