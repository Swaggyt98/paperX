"use client";
import { ReactFlow, Background, Controls } from "reactflow";
import "reactflow/dist/style.css";

type GraphNode = {
  id: number;
  label: string;
  paperId?: number;
};

type GraphEdge = {
  id: number;
  source: number;
  target: number;
  edgeType: string;
  weight: number;
};

export function PaperGraphView({
  nodes,
  edges,
  onNodeClick,
}: {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick: (nodeId: number) => void;
}) {
  const flowNodes = nodes.map((n) => ({
    id: String(n.id),
    data: { label: n.label },
    position: { x: 0, y: 0 },
  }));
  const flowEdges = edges.map((e) => ({
    id: String(e.id),
    source: String(e.source),
    target: String(e.target),
    label: e.edgeType,
    animated: false,
  }));
  return (
    <div
      data-testid="paper-graph-view"
      style={{ height: 600, width: "100%" }}
    >
      <ReactFlow
        nodes={flowNodes}
        edges={flowEdges}
        onNodeClick={(_, node) => onNodeClick(Number(node.id))}
        fitView
      >
        <Background />
        <Controls />
      </ReactFlow>
    </div>
  );
}
