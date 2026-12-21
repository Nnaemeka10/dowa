import { execFile } from "node:child_process";

export interface ExecResult {
  stdout: string;
  stderr: string;
}

export interface ExecOptions {
  timeoutMs?: number;
  maxBuffer?: number;
  cwd?: string;
}

export class ExecError extends Error {
  readonly exitCode: number | string | null;
  readonly stderr: string;
  readonly timedOut: boolean;

  constructor(
    message: string,
    exitCode: number | string | null,
    stderr: string,
    timedOut: boolean,
  ) {
    super(message);
    this.name = "ExecError";
    this.exitCode = exitCode;
    this.stderr = stderr;
    this.timedOut = timedOut;
  }
}

/**
 * Promisified execFile. SECURITY: execFile never spawns a shell — arguments
 * are passed verbatim to the binary, so a user-supplied URL can never be
 * interpreted as a shell command (no injection via `; rm -rf`, backticks...).
 */
export function execFileAsync(
  binary: string,
  args: readonly string[],
  options: ExecOptions = {},
): Promise<ExecResult> {
  const timeoutMs = options.timeoutMs ?? 120_000;

  return new Promise((resolve, reject) => {
    execFile(
      binary,
      [...args],
      {
        timeout: timeoutMs,
        maxBuffer: options.maxBuffer ?? 64 * 1024 * 1024, // yt-dlp JSON dumps can be large
        killSignal: "SIGKILL",
        windowsHide: true,
        ...(options.cwd !== undefined ? { cwd: options.cwd } : {}),
      },
      (error, stdout, stderr) => {
        if (error === null) {
          resolve({ stdout, stderr });
          return;
        }

        const err = error as NodeJS.ErrnoException & { killed?: boolean };
        const timedOut = err.killed === true;
        const trimmedStderr = stderr.trim();
        const firstStderrLine = trimmedStderr.split("\n")[0] ?? "";
        const exitCode =
          typeof err.code === "number" || typeof err.code === "string" ? err.code : null;

        let message: string;
        if (err.code === "ENOENT") {
          message = `Binary not found: "${binary}". Is it installed and on PATH?`;
        } else if (timedOut) {
          message = `"${binary}" timed out after ${timeoutMs}ms and was killed.`;
        } else {
          message = `"${binary}" failed (exit ${String(exitCode ?? "unknown")}): ${
            firstStderrLine || error.message
          }`;
        }

        reject(new ExecError(message, exitCode, trimmedStderr, timedOut));
      },
    );
  });
}
