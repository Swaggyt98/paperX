"use client";
import { useMemo } from "react";
import { ReactFlow, Background, Controls, Handle, Position } from "reactflow";
import "reactflow/dist/style.css";

const NODE_COLORS: Record<string, string> = {
  PAPER: "#2563eb",
  TOPIC: "#7c3aed",
  METHOD: "#16a34a",
  TASK: "#ea580c",
  DATASET: "#db2777",
};

export type GraphNode = {
  id: number;
  label: string;
  nodeType?: string;
  paperId?: number;
};

export type GraphEdge = {
  id: number;
  source: number;
  target: number;
  edgeType: string;
  weight: number;
};

function nodeStyle(nodeType: string | undefined): React.CSSProperties {
  const color = NODE_COLORS[nodeType ?? "PAPER"] ?? NODE_COLORS.PAPER;
  return {
    background: color,
    color: "#ffffff",
    padding: "6px 10px",
    borderRadius: 6,
    fontSize: 12,
    border: "1px solid rgba(0,0,0,0.2)",
    maxWidth: 200,
    textAlign: "center" as const,
    wordBreak: "break-word" as const,
  };
}

function FlowNode({ data }: { data: { label: string; nodeType: string } }) {
  return (
    <div style={nodeStyle(data.nodeType)}>
      <Handle type="target" position={Position.Top} style={{ background: "#555" }} />
      {data.label}
      <Handle type="source" position={Position.Bottom} style={{ background: "#555" }} />
    </div>
  );
}

const nodeTypes = { paperNode: FlowNode };

const NODE_RADIUS = 220;
const RING_SPACING = 110;
const CENTER_RADIUS = 90;

type PositionedNode = {
  id: string;
  type: "paperNode";
  data: { label: string; nodeType: string };
  position: { x: number; y: number };
};

function layoutNodes(nodes: GraphNode[]): PositionedNode[] {
  if (nodes.length === 0) return [];
  const centralTypes = new Set(["TOPIC", "METHOD", "TASK", "DATASET"]);
  const central: GraphNode[] = [];
  const peripheral: GraphNode[] = [];
  for (const node of nodes) {
    if (centralTypes.has((node.nodeType ?? "PAPER").toUpperCase())) {
      central.push(node);
    } else {
      peripheral.push(node);
    }
  }

  const centralPlaced: PositionedNode[] = central.map((n, i) => {
    const angle = central.length === 0 ? 0 : (i * 2 * Math.PI) / central.length;
    const r = central.length > 1 ? CENTER_RADIUS : 0;
    return {
      id: String(n.id),
      type: "paperNode",
      data: { label: n.label, nodeType: n.nodeType ?? "PAPER" },
      position: { x: Math.cos(angle) * r, y: Math.sin(angle) * r },
    };
  });

  const peripheralRadius = central.length === 0 ? NODE_RADIUS : NODE_RADIUS + RING_SPACING;
  const peripheralPlaced: PositionedNode[] = peripheral.map((n, i) => {
    const angle = (i * 2 * Math.PI) / peripheral.length;
    return {
      id: String(n.id),
      type: "paperNode",
      data: { label: n.label, nodeType: n.nodeType ?? "PAPER" },
      position: {
        x: Math.cos(angle) * peripheralRadius,
        y: Math.sin(angle) * peripheralRadius,
      },
    };
  });

  return [...centralPlaced, ...peripheralPlaced];
}

export function PaperGraphView({
  nodes,
  edges,
  onNodeClick,
}: {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick: (nodeId: number, nodeType?: string) => void;
}) {
  const flowNodes = useMemo(() => layoutNodes(nodes), [nodes]);
  const flowEdges = useMemo(
    () =>
      edges.map((e) => ({
        id: String(e.id),
        source: String(e.source),
        target: String(e.target),
        label: e.edgeType,
        animated: false,
      })),
    [edges]
  );
  return (
    <div
      data-testid="paper-graph-view"
      style={{ height: 600, width: "100%" }}
    >
      <ReactFlow
        nodes={flowNodes}
        edges={flowEdges}
        nodeTypes={nodeTypes}
        onNodeClick={(_, node) => onNodeClick(Number(node.id), (node.data as { nodeType?: string }).nodeType)}
        fitView
        fitViewOptions={{ padding: 0.2, maxZoom: 1.2, minZoom: 0.2 }}
      >
        <Background />
        <Controls />
      </ReactFlow>
    </div>
  );
}

export function nodeColorFor(nodeType: string | undefined): string {
  return NODE_COLORS[nodeType ?? "PAPER"] ?? NODE_COLORS.PAPER;
}
