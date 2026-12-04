/**
 * Pure geometry and normalization helpers for FinTech SVG charts and meters.
 */

export const FINTECH_CHART_COLORS = {
  indigo: "#5146D8",
  blue: "#3478F6",
  teal: "#12B8A6",
  emerald: "#16A879",
  amber: "#F59E0B",
  rose: "#E1495B",
  slate: "#94A3B8",
  navy: "#101B35",
};

/**
 * Computes SVG stroke-dasharray / stroke-dashoffset slices for a DonutChart.
 *
 * @param {Array<{label: string, value: number, color?: string, hint?: string}>} segments
 * @param {number} radius
 * @returns {{ total: number, circumference: number, slices: Array }}
 */
export function buildDonutSlices(segments = [], radius = 64) {
  const circumference = 2 * Math.PI * radius;
  const clean = (Array.isArray(segments) ? segments : [])
    .map((item, idx) => ({
      ...item,
      value: Math.max(0, Number(item?.value) || 0),
      color:
        item?.color ||
        Object.values(FINTECH_CHART_COLORS)[
          idx % Object.values(FINTECH_CHART_COLORS).length
        ],
    }))
    .filter((item) => item.value > 0);

  const total = clean.reduce((sum, item) => sum + item.value, 0);
  if (total <= 0) {
    return { total: 0, circumference, slices: [] };
  }

  let cumulativeOffset = 0;
  const slices = clean.map((item) => {
    const ratio = item.value / total;
    const arcLength = ratio * circumference;
    const slice = {
      ...item,
      ratio,
      percentage: Math.round(ratio * 1000) / 10,
      arcLength,
      dashArray: `${arcLength} ${circumference}`,
      dashOffset: cumulativeOffset === 0 ? 0 : -cumulativeOffset,
    };
    cumulativeOffset += arcLength;
    return slice;
  });

  return { total, circumference, slices };
}

/**
 * Safely computes clamped percentage between 0 and 100.
 */
export function clampPercent(value, max = 100) {
  const num = Number(value) || 0;
  const denom = Number(max) || 0;
  if (denom <= 0) return 0;
  return Math.max(0, Math.min(100, Math.round((num / denom) * 100)));
}

/**
 * Normalizes a time-series array into chart bar/trend geometry.
 */
export function buildSeriesChartGeometry(series = [], width = 560, height = 220, padding = { top: 20, right: 16, bottom: 32, left: 36 }) {
  const list = Array.isArray(series) ? series : [];
  const counts = list.map((d) => Math.max(0, Number(d?.count) || 0));
  const rawMax = Math.max(0, ...counts);
  const yMax = rawMax <= 0 ? 4 : Math.ceil(rawMax * 1.18);
  const innerW = Math.max(10, width - padding.left - padding.right);
  const innerH = Math.max(10, height - padding.top - padding.bottom);
  const stepX = list.length > 0 ? innerW / list.length : innerW;

  const bars = list.map((item, idx) => {
    const count = Math.max(0, Number(item?.count) || 0);
    const barW = Math.max(8, Math.min(28, stepX * 0.56));
    const centerX = padding.left + stepX * idx + stepX / 2;
    const barH = yMax > 0 ? (count / yMax) * innerH : 0;
    const x = centerX - barW / 2;
    const y = padding.top + innerH - barH;
    return {
      ...item,
      count,
      x,
      y,
      barW,
      barH,
      centerX,
    };
  });

  const polylinePoints = bars.map((b) => `${b.centerX.toFixed(1)},${b.y.toFixed(1)}`).join(" ");
  const baselineY = padding.top + innerH;
  const areaPath =
    bars.length > 0
      ? `M ${bars[0].centerX.toFixed(1)} ${baselineY.toFixed(1)} ` +
        bars.map((b) => `L ${b.centerX.toFixed(1)} ${b.y.toFixed(1)}`).join(" ") +
        ` L ${bars[bars.length - 1].centerX.toFixed(1)} ${baselineY.toFixed(1)} Z`
      : "";

  const ticks = [0, Math.round(yMax / 2), yMax];

  return {
    width,
    height,
    padding,
    innerW,
    innerH,
    baselineY,
    yMax,
    rawMax,
    ticks,
    bars,
    polylinePoints,
    areaPath,
  };
}
