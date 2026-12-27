#!/usr/bin/env node
// Offline harness that loads the real ToolPkg scripts with small mocks for the Operit host.
// With a fresh pairing code as the first argument it also exercises the live bridge on
// 127.0.0.1:48621, which can be reached through `adb forward tcp:48621 tcp:48621`.
import assert from "node:assert/strict";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const packageRoot = path.resolve(here, "..", "operit", "focusisle-bridge");
const manifestPath = path.join(packageRoot, "manifest.json");
const mainPath = path.join(packageRoot, "dist", "main.js");
const toolPath = path.join(packageRoot, "dist", "packages", "focus_isle.js");

const manifest = JSON.parse(await fs.readFile(manifestPath, "utf8"));
assert.equal(manifest.schema_version, 1);
assert.equal(manifest.toolpkg_id, "com.focusisle.bridge");
assert.equal(manifest.api_version, "1.0.0");
assert.equal(manifest.subpackages[0].entry, "dist/packages/focus_isle.js");
await fs.access(mainPath);
await fs.access(path.join(packageRoot, manifest.subpackages[0].entry));

let registeredHook = null;
globalThis.ToolPkg = {
    registerAppLifecycleHook(definition) {
        registeredHook = definition;
    },
};
const mainExports = {};
new Function("exports", await fs.readFile(mainPath, "utf8"))(mainExports);
assert.equal(typeof mainExports.registerToolPkg, "function");
assert.equal(mainExports.registerToolPkg(), true);
assert.equal(registeredHook.id, "focus_isle_bridge_app_create");
assert.equal(registeredHook.event, "application_on_create");
assert.equal(typeof registeredHook.function, "function");
assert.deepEqual(registeredHook.function(), { ok: true });

const toolSource = await fs.readFile(toolPath, "utf8");
const metadataMatch = toolSource.match(/\/\* METADATA\s*([\s\S]*?)\*\//);
assert.ok(metadataMatch, "METADATA block is present");
const metadata = JSON.parse(metadataMatch[1]);
assert.equal(metadata.name, "focus_isle");
assert.ok(Array.isArray(metadata.tools) && metadata.tools.length === 10);
const toolNames = metadata.tools.map((tool) => tool.name);
assert.deepEqual(toolNames, [
    "focusisle_pair",
    "focusisle_status",
    "focusisle_start_countdown",
    "focusisle_start_pomodoro",
    "focusisle_start_plan",
    "focusisle_pause",
    "focusisle_resume",
    "focusisle_skip",
    "focusisle_stop",
    "focusisle_stop_plan",
]);
const allowedParameterTypes = new Set(["string", "number", "integer", "boolean", "array", "object"]);
for (const tool of metadata.tools) {
    assert.ok(tool.description && tool.description.zh && tool.description.en, `${tool.name} has bilingual docs`);
    for (const parameter of tool.parameters) {
        assert.ok(allowedParameterTypes.has(parameter.type), `${tool.name}.${parameter.name} has a supported type`);
        assert.equal(typeof parameter.required, "boolean");
        assert.ok(parameter.description && parameter.description.zh && parameter.description.en);
    }
}
const planTool = metadata.tools.find((tool) => tool.name === "focusisle_start_plan");
const stepsParameter = planTool.parameters.find((parameter) => parameter.name === "steps");
assert.equal(stepsParameter.type, "array");
assert.equal(stepsParameter.required, true);

const configDir = await fs.mkdtemp(path.join(os.tmpdir(), "focusisle-toolpkg-"));
globalThis.getPluginConfigDir = () => configDir;
globalThis.Tools = {
    Files: {
        async read(filePath) {
            const content = await fs.readFile(filePath, "utf8");
            return { path: filePath, content, size: Buffer.byteLength(content, "utf8") };
        },
        async write(filePath, content, append = false) {
            await fs.mkdir(path.dirname(filePath), { recursive: true });
            if (append) await fs.appendFile(filePath, content, "utf8");
            else await fs.writeFile(filePath, content, "utf8");
            return { operation: append ? "append" : "write", path: filePath };
        },
    },
    Net: {
        async http(options) {
            const response = await fetch(options.url, {
                method: options.method || "GET",
                headers: options.headers || {},
                body: options.body,
                redirect: "manual",
                signal: AbortSignal.timeout(8000),
            });
            return {
                statusCode: response.status,
                statusMessage: response.statusText,
                content: await response.text(),
                headers: {},
                contentType: response.headers.get("content-type") || "",
                size: 0,
            };
        },
    },
};
const exportsObject = {};
new Function("exports", toolSource)(exportsObject);
for (const name of toolNames) {
    assert.equal(typeof exportsObject[name], "function", `${name} is exported`);
}

const report = { checks: [], configDir };
function record(name, detail) {
    report.checks.push({ name, detail });
    console.log(`ok - ${name}: ${detail}`);
}

const unpaired = await exportsObject.focusisle_status();
assert.equal(unpaired.success, false);
assert.equal(unpaired.code, "not_paired");
record("before pairing", unpaired.code);

for (const [name, params] of [
    ["empty steps", { steps: [] }],
    ["21 steps", { steps: Array.from({ length: 21 }, () => ({ duration_seconds: 1 })) }],
    ["zero duration", { steps: [{ duration_seconds: 0 }] }],
    ["non-numeric duration", { steps: [{ duration_seconds: "abc" }] }],
    ["missing duration", { steps: [{ label: "x" }] }],
    ["non-array steps", { steps: "not json" }],
]) {
    const rejected = await exportsObject.focusisle_start_plan(params);
    assert.equal(rejected.success, false, name);
    assert.equal(rejected.code, "invalid_argument", name);
}
record("start_plan offline validation", "empty/too many steps and bad durations rejected before pairing");

const pairingCode = process.argv[2];
if (pairingCode) {
    const invalidPort = await exportsObject.focusisle_pair({ code: pairingCode, port: "80" });
    assert.equal(invalidPort.success, false);
    assert.equal(invalidPort.code, "invalid_argument");

    const missingCode = await exportsObject.focusisle_pair({});
    assert.equal(missingCode.success, false);
    assert.equal(missingCode.code, "invalid_argument");

    const wrong = await exportsObject.focusisle_pair({ code: "WRONG234" });
    assert.equal(wrong.success, false);
    assert.equal(wrong.code, "invalid_code");

    const paired = await exportsObject.focusisle_pair({ code: pairingCode.toLowerCase() });
    assert.equal(paired.success, true, JSON.stringify(paired));
    assert.equal(paired.port, 48621);
    assert.equal("token" in paired, false, "pair result never exposes the bearer token");
    const configRaw = await fs.readFile(path.join(configDir, "focus_isle_bridge_config.json"), "utf8");
    const saved = JSON.parse(configRaw);
    assert.equal(saved.port, 48621);
    assert.ok(saved.token.length >= 40);
    assert.equal(JSON.stringify(paired).includes(saved.token), false);
    record("pair", `paired on port ${paired.port}, token persisted only in ToolPkg config`);

    const idleOrActive = await exportsObject.focusisle_status();
    assert.equal(idleOrActive.success, true, JSON.stringify(idleOrActive));
    if (idleOrActive.timer.status !== "idle" || idleOrActive.timer.plan_completed) {
        const cleared = await exportsObject.focusisle_stop_plan();
        if (!cleared.success) await exportsObject.focusisle_stop();
    }
    const idle = await exportsObject.focusisle_status();
    assert.equal(idle.success, true);
    assert.equal(idle.timer.status, "idle");
    record("status", "idle after cleanup");

    const started = await exportsObject.focusisle_start_countdown({
        duration_seconds: "20",
        label: "ToolPkg 测试",
    });
    assert.equal(started.success, true, JSON.stringify(started));
    assert.equal(started.timer.status, "running");
    assert.equal(started.timer.mode, "countdown");
    assert.equal(started.timer.label, "ToolPkg 测试");
    assert.ok(started.timer.remaining_ms > 0);
    record("start_countdown", `label=${started.timer.label}, remaining_ms=${started.timer.remaining_ms}`);

    const busy = await exportsObject.focusisle_start_countdown({ duration_seconds: "5" });
    assert.equal(busy.success, false);
    assert.equal(busy.code, "busy");
    assert.equal(busy.timer.running ?? busy.timer.status, "running");
    record("conflict without replace", `${busy.code}; current status returned`);

    const paused = await exportsObject.focusisle_pause();
    assert.equal(paused.success, true);
    assert.equal(paused.timer.status, "paused");
    const pauseAgain = await exportsObject.focusisle_pause();
    assert.equal(pauseAgain.success, true);
    assert.equal(pauseAgain.message, "计时已经暂停");
    const statusPaused = await exportsObject.focusisle_status();
    assert.equal(statusPaused.timer.status, "paused");
    assert.ok(statusPaused.timer.remaining_ms > 0);
    const resumed = await exportsObject.focusisle_resume();
    assert.equal(resumed.success, true);
    assert.equal(resumed.timer.status, "running");
    record("pause/resume", "paused idempotently, status matched, resumed");

    const invalidNumber = await exportsObject.focusisle_start_countdown({ duration_seconds: "abc" });
    assert.equal(invalidNumber.success, false);
    assert.equal(invalidNumber.code, "invalid_argument");
    const zeroDuration = await exportsObject.focusisle_start_countdown({ duration_seconds: "0" });
    assert.equal(zeroDuration.success, false);
    assert.equal(zeroDuration.code, "invalid_argument");
    const invalidBool = await exportsObject.focusisle_start_countdown({
        duration_seconds: "10",
        trigger_workflow: "maybe",
    });
    assert.equal(invalidBool.success, false);
    assert.equal(invalidBool.code, "invalid_argument");
    record("argument validation", "non-integer, zero duration and bad booleans rejected");

    const pomodoro = await exportsObject.focusisle_start_pomodoro({
        focus_minutes: "1",
        short_break_minutes: "1",
        long_break_minutes: "2",
        rounds_before_long_break: "2",
        auto_start_breaks: "false",
        auto_start_focus: "false",
        label: "ToolPkg 番茄",
        replace: "true",
    });
    assert.equal(pomodoro.success, true, JSON.stringify(pomodoro));
    assert.equal(pomodoro.timer.status, "running");
    assert.equal(pomodoro.timer.mode, "pomodoro");
    assert.equal(pomodoro.timer.phase, "focus");
    assert.equal(pomodoro.timer.label, "ToolPkg 番茄");
    assert.equal(pomodoro.timer.rounds_before_long_break, 2);
    record("start_pomodoro replace", "explicit replace started a 1/1/2 minute pomodoro with 2 rounds");

    const skipped = await exportsObject.focusisle_skip();
    assert.equal(skipped.success, true);
    assert.equal(skipped.timer.status, "ready");
    assert.equal(skipped.timer.phase, "short_break");
    assert.equal(skipped.timer.completed_round, 0);
    const startBreak = await exportsObject.focusisle_resume();
    assert.equal(startBreak.success, true);
    assert.equal(startBreak.timer.status, "running");
    assert.equal(startBreak.timer.phase, "short_break");
    const stopped = await exportsObject.focusisle_stop();
    assert.equal(stopped.success, true);
    assert.equal(stopped.timer.status, "idle");
    const stopAgain = await exportsObject.focusisle_stop();
    assert.equal(stopAgain.success, true);
    assert.equal(stopAgain.timer.status, "idle");
    record("skip/resume/stop", "ready break started, session stopped idempotently");

    async function waitFor(predicate, timeoutMs, label) {
        const deadline = Date.now() + timeoutMs;
        let last = null;
        while (Date.now() < deadline) {
            last = await predicate();
            if (last) return last;
            await new Promise((resolve) => setTimeout(resolve, 150));
        }
        throw new Error(`Timed out waiting for ${label}; last=${JSON.stringify(last)}`);
    }

    const firstPlan = await exportsObject.focusisle_start_plan({
        plan_label: "ToolPkg 计划",
        steps: [
            { label: "第一步", duration_seconds: 2 },
            { label: "第二步", duration_seconds: 6 },
        ],
    });
    assert.equal(firstPlan.success, true, JSON.stringify(firstPlan));
    assert.equal(firstPlan.timer.status, "running");
    assert.equal(firstPlan.timer.mode, "plan");
    assert.equal(firstPlan.timer.phase, "plan");
    assert.equal(firstPlan.timer.label, "第一步");
    assert.equal(firstPlan.timer.plan_label, "ToolPkg 计划");
    assert.equal(firstPlan.timer.step_index, 1);
    assert.equal(firstPlan.timer.step_total, 2);
    assert.equal(firstPlan.timer.steps_completed, 0);
    assert.equal(firstPlan.timer.step_label, "第一步");
    assert.equal(firstPlan.timer.next_step_index, 2);
    assert.equal(firstPlan.timer.next_step_label, "第二步");
    assert.equal(firstPlan.timer.auto_advance, true);
    assert.equal(firstPlan.timer.plan_completed, false);
    assert.ok(firstPlan.timer.remaining_ms > 0);

    const secondStep = await waitFor(async () => {
        const current = await exportsObject.focusisle_status();
        return current.success && current.timer.mode === "plan" && current.timer.step_index === 2
            ? current.timer
            : null;
    }, 8000, "plan auto-advance to step 2");
    assert.equal(secondStep.status, "running");
    assert.equal(secondStep.steps_completed, 1);
    assert.equal(secondStep.step_label, "第二步");
    assert.equal(secondStep.label, "第二步");
    assert.equal(secondStep.next_step_index, undefined);
    assert.equal(secondStep.next_step_label, undefined);
    assert.ok(secondStep.remaining_ms > 0);
    record("start_plan auto-advance", "step 1 finished and status reported step 2/2 with next metadata cleared");

    const skipPlan = await exportsObject.focusisle_skip();
    assert.equal(skipPlan.success, false);
    assert.equal(skipPlan.code, "unsupported");
    const stoppedPlan = await exportsObject.focusisle_stop_plan();
    assert.equal(stoppedPlan.success, true, JSON.stringify(stoppedPlan));
    assert.equal(stoppedPlan.timer.status, "idle");
    assert.equal(stoppedPlan.timer.plan_completed, false);
    assert.equal(stoppedPlan.timer.plan_label, undefined);
    await new Promise((resolve) => setTimeout(resolve, 900));
    const afterStopPlan = await exportsObject.focusisle_status();
    assert.equal(afterStopPlan.timer.status, "idle");
    assert.equal(afterStopPlan.timer.plan_completed, false);
    const stopPlanAgain = await exportsObject.focusisle_stop_plan();
    assert.equal(stopPlanAgain.success, true);
    record("stop_plan", "ended the active queue, skip rejected, idempotent afterwards");

    const heldPlan = await exportsObject.focusisle_start_plan({
        plan_label: "停住测试",
        auto_advance: false,
        steps: [
            { label: "停住一", duration_seconds: 1 },
            { label: "停住二", duration_seconds: 1 },
        ],
    });
    assert.equal(heldPlan.success, true, JSON.stringify(heldPlan));
    const readyStep = await waitFor(async () => {
        const current = await exportsObject.focusisle_status();
        return current.success && current.timer.mode === "plan" && current.timer.status === "ready"
            ? current.timer
            : null;
    }, 6000, "plan hold in ready after step 1");
    assert.equal(readyStep.step_index, 2);
    assert.equal(readyStep.step_label, "停住二");
    assert.equal(readyStep.steps_completed, 1);
    assert.equal(readyStep.auto_advance, false);
    assert.equal(readyStep.next_step_label, undefined);
    assert.ok(readyStep.remaining_ms > 0 && readyStep.remaining_ms <= 1000);
    const resumeStep = await exportsObject.focusisle_resume();
    assert.equal(resumeStep.success, true, JSON.stringify(resumeStep));
    assert.equal(resumeStep.timer.status, "running");
    assert.equal(resumeStep.timer.step_index, 2);
    assert.equal(resumeStep.timer.mode, "plan");
    const completedPlan = await waitFor(async () => {
        const current = await exportsObject.focusisle_status();
        return current.success && current.timer.plan_completed === true ? current.timer : null;
    }, 6000, "plan completion summary");
    assert.equal(completedPlan.status, "idle");
    assert.equal(completedPlan.plan_label, "停住测试");
    assert.equal(completedPlan.step_total, 2);
    assert.equal(completedPlan.steps_completed, 2);
    assert.equal(completedPlan.step_index, undefined);
    assert.equal(completedPlan.step_label, undefined);
    const clearedPlan = await exportsObject.focusisle_stop_plan();
    assert.equal(clearedPlan.success, true, JSON.stringify(clearedPlan));
    assert.equal(clearedPlan.timer.plan_completed, false);
    assert.equal(clearedPlan.timer.plan_label, undefined);
    record("auto_advance=false + resume", "held READY at step 2, resumed to natural completion, summary cleared");

    const busyPlan = await exportsObject.focusisle_start_plan({
        steps: [{ label: "占用", duration_seconds: 10 }],
    });
    assert.equal(busyPlan.success, true, JSON.stringify(busyPlan));
    const conflictPlan = await exportsObject.focusisle_start_plan({
        steps: [{ label: "冲突", duration_seconds: 5 }],
    });
    assert.equal(conflictPlan.success, false);
    assert.equal(conflictPlan.code, "busy");
    assert.equal(conflictPlan.timer.mode, "plan");
    const stoppedBusyPlan = await exportsObject.focusisle_stop_plan();
    assert.equal(stoppedBusyPlan.success, true);
    record("start_plan conflict", "second plan without replace returned busy and kept the first");

    const countdownForStopPlan = await exportsObject.focusisle_start_countdown({
        duration_seconds: 10,
        label: "非计划",
    });
    assert.equal(countdownForStopPlan.success, true, JSON.stringify(countdownForStopPlan));
    const rejectedStopPlan = await exportsObject.focusisle_stop_plan();
    assert.equal(rejectedStopPlan.success, false);
    assert.equal(rejectedStopPlan.code, "invalid_state");
    const stillCountdown = await exportsObject.focusisle_status();
    assert.equal(stillCountdown.timer.mode, "countdown");
    assert.equal(stillCountdown.timer.status, "running");
    await exportsObject.focusisle_stop();
    record("stop_plan guard", "non-plan timer rejected stop_plan and stayed running");

    for (const [name, params] of [
        ["empty steps", { steps: [] }],
        ["21 steps", { steps: Array.from({ length: 21 }, () => ({ duration_seconds: 1 })) }],
        ["zero duration", { steps: [{ duration_seconds: 0 }] }],
        ["non-numeric duration", { steps: [{ duration_seconds: "abc" }] }],
        ["missing duration", { steps: [{ label: "x" }] }],
        ["bad boolean", { steps: [{ duration_seconds: 1 }], auto_advance: "maybe" }],
    ]) {
        const rejected = await exportsObject.focusisle_start_plan(params);
        assert.equal(rejected.success, false, name);
        assert.equal(rejected.code, "invalid_argument", name);
    }
    const finalIdle = await exportsObject.focusisle_status();
    assert.equal(finalIdle.timer.status, "idle");
    record("start_plan argument validation", "bad steps/durations/booleans rejected while paired");

    const configFile = path.join(configDir, "focus_isle_bridge_config.json");
    // A valid but unused port: readConfig falls back to 48621 for out-of-range values, so this
    // must be a real port number to exercise the refused-connection path.
    await fs.writeFile(configFile, JSON.stringify({ token: saved.token, port: 48622 }), "utf8");
    const unreachable = await exportsObject.focusisle_status();
    assert.equal(unreachable.success, false);
    assert.equal(unreachable.code, "bridge_unreachable");
    assert.ok(unreachable.message.includes("启用本机控制桥"));
    await fs.writeFile(configFile, JSON.stringify({ token: saved.token, port: 48621 }), "utf8");
    record("unreachable bridge", "returns an actionable Chinese message without throwing");

    report.liveChecks = true;
} else {
    console.log("No pairing code supplied; live bridge checks skipped.");
}
console.log(JSON.stringify({ ok: true, checks: report.checks.length, configDir }, null, 2));
