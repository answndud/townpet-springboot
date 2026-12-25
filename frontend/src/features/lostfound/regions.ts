type Point = { latitude: number; longitude: number };

// Broad search centres for the portfolio's supported Seoul areas; never exact sighting coordinates.
export const SEARCH_REGIONS = [
  { label: "마포·서대문", latitude: 37.555, longitude: 126.915 },
  { label: "성동·광진", latitude: 37.545, longitude: 127.045 },
  { label: "송파·강동", latitude: 37.515, longitude: 127.10 },
  { label: "용산·중구", latitude: 37.54, longitude: 126.98 },
  { label: "강남·서초", latitude: 37.49, longitude: 127.03 },
] as const;

// Approximate centres, so that a person can name a neighbourhood instead of typing coordinates.
export const NEIGHBORHOODS: ReadonlyArray<Point & { label: string }> = [
  { label: "합정동", latitude: 37.5496, longitude: 126.9139 },
  { label: "서교동", latitude: 37.5553, longitude: 126.9200 },
  { label: "망원동", latitude: 37.5560, longitude: 126.9050 },
  { label: "연남동", latitude: 37.5630, longitude: 126.9230 },
  { label: "성산동", latitude: 37.5640, longitude: 126.9100 },
  { label: "상암동", latitude: 37.5780, longitude: 126.8930 },
  { label: "공덕동", latitude: 37.5450, longitude: 126.9520 },
  { label: "연희동", latitude: 37.5710, longitude: 126.9330 },
  { label: "신촌동", latitude: 37.5610, longitude: 126.9400 },
  { label: "홍제동", latitude: 37.5870, longitude: 126.9440 },
  { label: "성수동", latitude: 37.5430, longitude: 127.0540 },
  { label: "왕십리", latitude: 37.5640, longitude: 127.0290 },
  { label: "옥수동", latitude: 37.5420, longitude: 127.0170 },
  { label: "화양동", latitude: 37.5460, longitude: 127.0710 },
  { label: "자양동", latitude: 37.5340, longitude: 127.0750 },
  { label: "구의동", latitude: 37.5430, longitude: 127.0860 },
  { label: "잠실동", latitude: 37.5110, longitude: 127.0860 },
  { label: "석촌동", latitude: 37.5030, longitude: 127.1040 },
  { label: "방이동", latitude: 37.5130, longitude: 127.1170 },
  { label: "문정동", latitude: 37.4860, longitude: 127.1240 },
  { label: "천호동", latitude: 37.5430, longitude: 127.1270 },
  { label: "길동", latitude: 37.5390, longitude: 127.1420 },
  { label: "이태원동", latitude: 37.5400, longitude: 126.9920 },
  { label: "한남동", latitude: 37.5360, longitude: 127.0050 },
  { label: "이촌동", latitude: 37.5200, longitude: 126.9720 },
  { label: "후암동", latitude: 37.5500, longitude: 126.9770 },
  { label: "신당동", latitude: 37.5590, longitude: 127.0140 },
  { label: "역삼동", latitude: 37.4990, longitude: 127.0370 },
  { label: "삼성동", latitude: 37.5120, longitude: 127.0570 },
  { label: "논현동", latitude: 37.5120, longitude: 127.0300 },
  { label: "대치동", latitude: 37.4970, longitude: 127.0610 },
  { label: "서초동", latitude: 37.4900, longitude: 127.0190 },
  { label: "반포동", latitude: 37.5030, longitude: 127.0040 },
  { label: "양재동", latitude: 37.4720, longitude: 127.0390 },
];

function kilometres(a: Point, b: Point) {
  return Math.hypot((a.latitude - b.latitude) * 111, (a.longitude - b.longitude) * 88);
}

function byDistance<T extends Point>(places: readonly T[], point: Point) {
  return places.map((place) => ({ place, distance: kilometres(place, point) })).sort((a, b) => a.distance - b.distance);
}

export function nearbyNeighborhoods(point: Point, count: number) {
  return byDistance(NEIGHBORHOODS, point).slice(0, count).map(({ place }) => place);
}

export function approximateArea(point: Point) {
  const [neighborhood] = byDistance(NEIGHBORHOODS, point);
  if (neighborhood.distance <= 1.2) return `${neighborhood.place.label} 근처`;
  const [region] = byDistance(SEARCH_REGIONS, point);
  return region.distance <= 7 ? `${region.place.label} 인근` : "근사 위치 공개";
}
