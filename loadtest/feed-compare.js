import { get } from "./common.js";

// Closed model without pacing: each VU sends its next request as soon as the last one is answered,
// so throughput is about VUS / latency until something saturates.
export const options = {
  vus: Number(__ENV.VUS || 1),
  duration: __ENV.DURATION || "15s",
  summaryTrendStats: ["avg", "min", "med", "max", "p(95)", "p(99)"],
  thresholds: { checks: ["rate>0.99"] },
};

export default function () {
  get(__ENV.FEED_PATH || "/api/v1/discovery?limit=20", "feed");
}
