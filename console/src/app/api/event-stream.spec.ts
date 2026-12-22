import { readEvents } from './event-stream';

async function read(...chunks: Uint8Array<ArrayBuffer>[]) {
  const body = new ReadableStream<Uint8Array<ArrayBuffer>>({
    start(controller) {
      chunks.forEach((chunk) => controller.enqueue(chunk));
      controller.close();
    },
  });
  const events = [];
  for await (const event of readEvents(body)) {
    events.push(event);
  }
  return events;
}

describe('readEvents', () => {
  it('reads events and skips comments', async () => {
    const text = ':waiting\n\nid:1\nevent:step\ndata:{"a":1}\n\nid: 2\ndata: {"a":2}\n\n';

    expect(await read(new TextEncoder().encode(text))).toEqual([
      { id: '1', data: '{"a":1}' },
      { id: '2', data: '{"a":2}' },
    ]);
  });

  it('joins events split at any byte', async () => {
    const bytes = new TextEncoder().encode('id:1\ndata:ação\n\nid:2\ndata:x\n\n');
    const singleBytes = Array.from(bytes, (_, index) => bytes.slice(index, index + 1));

    expect(await read(...singleBytes)).toEqual([
      { id: '1', data: 'ação' },
      { id: '2', data: 'x' },
    ]);
  });

  it('drops an event cut by a lost connection', async () => {
    expect(await read(new TextEncoder().encode('id:1\ndata:x\n\nid:2\ndata:{"a'))).toEqual([
      { id: '1', data: 'x' },
    ]);
  });
});
