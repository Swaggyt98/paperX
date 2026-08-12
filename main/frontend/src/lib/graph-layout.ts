import type { GraphEdge, GraphNode } from "@/components/graph/PaperGraphView";

export type GraphLayoutNode = GraphNode & {
  position: { x: number; y: number };
  radius: number;
  degree: number;
};

export function layoutGraph(nodes: GraphNode[], edges: GraphEdge[]): GraphLayoutNode[] {
  if (nodes.length === 0) return [];
  const degree = new Map(nodes.map((node) => [node.id, 0]));
  const weight = new Map(nodes.map((node) => [node.id, 0]));
  for (const edge of edges) {
    degree.set(edge.source, (degree.get(edge.source) ?? 0) + 1);
    degree.set(edge.target, (degree.get(edge.target) ?? 0) + 1);
    weight.set(edge.source, (weight.get(edge.source) ?? 0) + edge.weight);
    weight.set(edge.target, (weight.get(edge.target) ?? 0) + edge.weight);
  }
  const sorted = [...nodes].sort((left, right) =>
    (degree.get(right.id) ?? 0) - (degree.get(left.id) ?? 0) || left.id - right.id,
  );
  const maxPerRing = 10;
  return sorted.map((node, index) => {
    const nodeDegree = degree.get(node.id) ?? 0;
    if (index === 0) return { ...node, position: { x: 0, y: 0 }, radius: Math.min(40, 12 + Math.sqrt(Math.max(1, nodeDegree)) * 5), degree: nodeDegree };
    const offset = index - 1;
    const ring = Math.floor(offset / maxPerRing);
    const ringStart = ring * maxPerRing;
    const ringCount = Math.min(maxPerRing, sorted.length - 1 - ringStart);
    const angle = ((offset - ringStart) / ringCount) * Math.PI * 2 - Math.PI / 2;
    const distance = 190 + ring * 120;
    return {
      ...node,
      position: { x: Math.cos(angle) * distance, y: Math.sin(angle) * distance },
      radius: Math.min(40, 9 + Math.sqrt(Math.max(0.25, weight.get(node.id) ?? nodeDegree)) * 4),
      degree: nodeDegree,
    };
  });
}
