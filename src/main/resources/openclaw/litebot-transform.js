const APP_BASE_URL = process.env.LITEBOT_APP_URL ?? 'http://localhost:8080';
const WEBHOOK_TOKEN = process.env.LITEBOT_WEBHOOK_TOKEN ?? 'change-me-webhook-token';

function firstText(...values) {
    for (const value of values) {
        if (typeof value === 'string' && value.trim()) {
            return value.trim();
        }
    }
    return '';
}

function normalisePayload(event = {}) {
    const channel = firstText(event.channel, event.source, event.transport).toLowerCase() || 'telegram';
    const source = channel === 'whatsapp' ? 'WHATSAPP' : 'TELEGRAM';
    const userId = firstText(
        event.userId,
        event.from,
        event.chatId,
        event.chat?.id != null ? String(event.chat.id) : '',
        event.sender?.id,
        event.message?.from,
    );
    const message = firstText(
        event.message,
        event.text,
        event.body,
        event.message?.text,
        event.payload?.text,
    );
    const to = firstText(event.to, userId);

    return {
        userId,
        source,
        message,
        channel,
        to,
    };
}

export default async function litebotTransform(event = {}) {
    const payload = normalisePayload(event);

    if (!payload.userId || !payload.message) {
        return {
            forwarded: false,
            deliver: false,
            reason: 'Missing userId or message in inbound event',
            payload,
        };
    }

    const response = await fetch(`${APP_BASE_URL}/webhook/openclaw/message`, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${WEBHOOK_TOKEN}`,
        },
        body: JSON.stringify(payload),
    });

    if (!response.ok) {
        const body = await response.text();
        throw new Error(`Litebot webhook failed: ${response.status} ${body}`);
    }

    const result = await response.json().catch(async () => {
        return {reply: await response.text()};
    });

    const reply = firstText(
        result.reply,
        result.message,
        result.text,
        result.body,
    );

    return {
        forwarded: true,
        deliver: true,
        channel: payload.channel,
        to: payload.to,
        message: reply || 'I processed your message, but no reply text was returned.',
        payload,
        result,
    };
}

