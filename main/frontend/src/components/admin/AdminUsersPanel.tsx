"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiClientError } from "@/lib/api";
import type { AdminUserSummary } from "@/types";

const KNOWN_ROLES = ["USER", "ROOT"] as const;

export function AdminUsersPanel() {
  const [users, setUsers] = useState<AdminUserSummary[]>([]);
  const [total, setTotal] = useState(0);
  const [usernameFilter, setUsernameFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [loading, setLoading] = useState(false);
  const [errorCode, setErrorCode] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [savingId, setSavingId] = useState<string | number | null>(null);

  async function loadUsers() {
    setLoading(true);
    setErrorCode(null);
    setErrorMessage(null);
    try {
      const response = await apiClient.listAdminUsers({
        username: usernameFilter || undefined,
        status: statusFilter || undefined,
        page: 0,
        size: 100,
      });
      setUsers(response.list);
      setTotal(response.total);
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "ADMIN_LOAD_FAILED");
      setErrorMessage("加载用户失败");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void loadUsers();
  }, []);

  async function handleToggleWhitelist(user: AdminUserSummary, enabled: boolean) {
    setSavingId(user.id);
    setErrorCode(null);
    setErrorMessage(null);
    try {
      const updated = await apiClient.updateAdminUserWhitelist(user.id, enabled, enabled ? "授权" : "撤销");
      setUsers((current) => current.map((row) => (row.id === updated.id ? updated : row)));
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "ADMIN_WHITELIST_FAILED");
      setErrorMessage("更新白名单失败");
    } finally {
      setSavingId(null);
    }
  }

  async function handleRoleChange(user: AdminUserSummary, role: string, checked: boolean) {
    setSavingId(user.id);
    setErrorCode(null);
    setErrorMessage(null);
    const next = new Set(user.roles);
    if (checked) {
      next.add(role);
    } else {
      next.delete(role);
    }
    const ordered = Array.from(next).sort();
    try {
      const updated = await apiClient.updateAdminUserRoles(user.id, ordered);
      setUsers((current) => current.map((row) => (row.id === updated.id ? updated : row)));
    } catch (error) {
      setErrorCode(error instanceof ApiClientError ? error.code : "ADMIN_ROLE_FAILED");
      setErrorMessage("更新角色失败");
    } finally {
      setSavingId(null);
    }
  }

  return (
    <section className="panel">
      <header className="panel-header">
        <h2>用户列表 · {total}</h2>
        <div className="filter-row">
          <input
            type="text"
            placeholder="按用户名筛选"
            value={usernameFilter}
            onChange={(event) => setUsernameFilter(event.target.value)}
            aria-label="用户名筛选"
          />
          <select
            value={statusFilter}
            onChange={(event) => setStatusFilter(event.target.value)}
            aria-label="状态筛选"
          >
            <option value="">全部状态</option>
            <option value="ENABLED">启用</option>
            <option value="DISABLED">停用</option>
          </select>
          <button type="button" onClick={loadUsers} disabled={loading}>
            {loading ? "加载中..." : "刷新"}
          </button>
        </div>
      </header>
      {errorCode ? (
        <p className="error-text">
          {errorMessage}：{errorCode}
        </p>
      ) : null}
      <table className="admin-table">
        <thead>
          <tr>
            <th>用户名</th>
            <th>状态</th>
            <th>付费</th>
            <th>白名单</th>
            <th>角色</th>
            <th>创建时间</th>
          </tr>
        </thead>
        <tbody>
          {users.map((user) => (
            <tr key={user.id}>
              <td>{user.username}</td>
              <td>{user.status}</td>
              <td>{user.paidEnabled ? "是" : "否"}</td>
              <td>
                <label className="switch">
                  <input
                    type="checkbox"
                    checked={user.whitelistEnabled}
                    disabled={savingId === user.id}
                    onChange={(event) => handleToggleWhitelist(user, event.target.checked)}
                  />
                  {user.whitelistEnabled ? "已启用" : "未启用"}
                </label>
              </td>
              <td>
                {KNOWN_ROLES.map((role) => (
                  <label key={role} className="role-chip">
                    <input
                      type="checkbox"
                      checked={user.roles.includes(role)}
                      disabled={savingId === user.id}
                      onChange={(event) => handleRoleChange(user, role, event.target.checked)}
                    />
                    {role}
                  </label>
                ))}
              </td>
              <td>{user.createdAt ? new Date(user.createdAt).toLocaleString() : "-"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}
