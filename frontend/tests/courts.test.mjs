import assert from 'node:assert/strict'
import test from 'node:test'
import { bookingCourtLabel, courtLabel, numberedSport, timeOptions } from '../src/courts.ts'

function court(id, statuses, enabled = true) {
  return { id, name: id + ' 号场', enabled, slots: statuses.map((status, i) => ({ hour: 9 + i, status })) }
}

test('篮球和羽毛球的默认场地显示为 1 号场，其他项目不显示默认名称', () => {
  for (const category of ['羽毛球', '篮球']) {
    assert.equal(courtLabel('默认场地', category), '1 号场')
    assert.equal(courtLabel('2号场地', category), '2 号场')
    assert.equal(bookingCourtLabel({ venueCategory: category, courtName: '默认场地' }), '1 号场')
  }
  for (const category of ['足球', '网球', '游泳', '健身']) {
    assert.equal(numberedSport(category), false)
    assert.equal(bookingCourtLabel({ venueCategory: category, courtName: '默认场地' }), '')
  }
})

test('两小时预约不能拼接不同场地的空闲时间，暂停场地不计入余量', () => {
  const courts = [
    court(1, ['AVAILABLE', 'BUSY']),
    court(2, ['BUSY', 'AVAILABLE']),
    court(3, ['AVAILABLE', 'AVAILABLE'], false),
  ]
  assert.deepEqual(timeOptions(courts, 1, 11).map(s => s.free.map(c => c.id)), [[1], [2]])
  const result = timeOptions(courts, 2, 11)
  assert.equal(result.length, 1)
  assert.equal(result[0].status, 'BUSY')
  assert.deepEqual(result[0].free, [])
  assert.deepEqual(result[0].choices.map(c => c.status), ['BUSY', 'BUSY', 'CLOSED'])
})

test('只允许连续空闲的场地，已过时和未开放时段不可预约', () => {
  const courts = [
    court(1, ['EXPIRED', 'AVAILABLE', 'AVAILABLE', 'CLOSED']),
    court(2, ['EXPIRED', 'BUSY', 'AVAILABLE', 'CLOSED']),
  ]
  const [past, open, closed] = timeOptions(courts, 2, 13)
  assert.equal(past.status, 'EXPIRED')
  assert.deepEqual(open.free.map(c => c.id), [1])
  assert.equal(closed.status, 'CLOSED')
})
