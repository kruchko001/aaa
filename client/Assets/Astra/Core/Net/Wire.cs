using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Text;

namespace Astra.Net
{
    /// <summary>
    /// How texts travel between the app and the server. Most of them are short, and in a short text packing finds nothing to save: so both sides know beforehand what usually
    /// stands in them, and only what is different travels. Wire.java on the server is the other end and describes the form; golden/wire.json holds both to the same.
    /// </summary>
    public static class Wire
    {
        /// <summary>The app calls itself this in User-Agent: so the server knows that it can unpack.</summary>
        public const string Speaks = "Astra/1";
        /// <summary>For requests. What it really is the server sees from the first byte.</summary>
        public const string Type = "a/1";
        private const byte Mark = 1;
        private const int Shortest = 3, Longest = 258, Slots = 1 << 13, Tries = 64;

        // ------------------------------------------------------------------ unpacking

        public static string Read(byte[] body)
        {
            if (body == null || body.Length == 0) return "";
            if (body[0] != Mark) return Encoding.UTF8.GetString(body);
            // C# cannot be told of a dictionary. But it reads one that stands in front, in a block of its own that is not packed.
            using MemoryStream all = new(Usual.Length + body.Length + 5);
            all.WriteByte(0);
            all.WriteByte((byte)Usual.Length);
            all.WriteByte((byte)(Usual.Length >> 8));
            all.WriteByte((byte)~Usual.Length);
            all.WriteByte((byte)(~Usual.Length >> 8));
            all.Write(Usual, 0, Usual.Length);
            all.Write(body, 1, body.Length - 1);
            all.Position = 0;
            using DeflateStream zip = new(all, CompressionMode.Decompress);
            using MemoryStream text = new(Usual.Length + body.Length * 5);
            zip.CopyTo(text);
            if (text.Length < Usual.Length) throw new InvalidDataException("a packed text ends too early");
            return Encoding.UTF8.GetString(text.GetBuffer(), Usual.Length, (int)text.Length - Usual.Length);
        }

        // ------------------------------------------------------------------ packing

        /// <summary>
        /// The text as it is if packing it saves nothing. C# cannot pack with a dictionary, so this does it: whatever has stood before, there or in the text itself, is named
        /// by its distance and length, and written with the fixed code of deflate. Requests are short; no better code would pay for its own description.
        /// </summary>
        public static byte[] Pack(string text)
        {
            byte[] plain = Encoding.UTF8.GetBytes(text);
            if (plain.Length > short.MaxValue - Usual.Length) return plain; // no distance reaches further
            byte[] all = new byte[Usual.Length + plain.Length];
            Buffer.BlockCopy(Usual, 0, all, 0, Usual.Length);
            Buffer.BlockCopy(plain, 0, all, Usual.Length, plain.Length);
            int[] last = new int[Slots], before = new int[all.Length];
            Array.Fill(last, -1);
            int known = 0;
            void Learn(int to)
            {
                for (; known < to && known + Shortest <= all.Length; known++)
                {
                    int slot = Slot(all, known);
                    (before[known], last[slot]) = (last[slot], known);
                }
            }
            (int length, int distance) Best(int at)
            {
                (int length, int distance) best = (0, 0);
                if (at + Shortest > all.Length) return best;
                Learn(at);
                int most = Math.Min(Longest, all.Length - at);
                for (int from = last[Slot(all, at)], i = 0; from >= 0 && i < Tries; from = before[from], i++)
                {
                    int n = 0;
                    while (n < most && all[from + n] == all[at + n]) n++;
                    if (n > best.length) best = (n, at - from);
                }
                return best.length < Shortest ? (0, 0) : best;
            }

            Bits bits = new();
            bits.Add(1, 1); // the last block
            bits.Add(1, 2); // with the fixed code
            for (int at = Usual.Length; at < all.Length;)
            {
                (int length, int distance) = Best(at);
                if (length > 0 && Best(at + 1).length > length) length = 0; // it is worth waiting for the next letter
                if (length == 0)
                {
                    bits.Letter(all[at++]);
                    continue;
                }
                bits.Copy(length, distance);
                at += length;
            }
            bits.Letter(256); // the end
            byte[] packed = bits.Done(Mark);
            return packed.Length < plain.Length ? packed : plain;
        }

        private static int Slot(byte[] all, int at) => ((all[at] << 16 | all[at + 1] << 8 | all[at + 2]) * -1640531535 >> 8) & (Slots - 1);

        private sealed class Bits
        {
            private static readonly int[] Lengths = { 3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258 };
            private static readonly int[] MoreLength = { 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0 };
            private readonly List<byte> all = new();
            private int waiting, count;

            /// <summary>The lowest bit first.</summary>
            public void Add(int value, int many)
            {
                waiting |= value << count;
                for (count += many; count >= 8; count -= 8, waiting >>= 8) all.Add((byte)waiting);
            }

            /// <summary>Codes go the other way round.</summary>
            private void Code(int code, int many)
            {
                int turned = 0;
                for (int i = 0; i < many; i++) turned |= (code >> i & 1) << (many - 1 - i);
                Add(turned, many);
            }

            public void Letter(int letter)
            {
                if (letter < 144) Code(0x30 + letter, 8);
                else if (letter < 256) Code(0x190 + letter - 144, 9);
                else if (letter < 280) Code(letter - 256, 7);
                else Code(0xC0 + letter - 280, 8);
            }

            public void Copy(int length, int distance)
            {
                int i = Lengths.Length - 1;
                while (Lengths[i] > length) i--;
                Letter(257 + i);
                Add(length - Lengths[i], MoreLength[i]);
                // distances: 1 2 3 4, then two steps for every further bit
                int d = distance - 1;
                if (d < 4)
                {
                    Code(d, 5);
                    return;
                }
                int more = 0;
                while (d >> more + 1 >= 2) more++;
                Code(2 * more + (d >> more), 5);
                Add(d & (1 << more) - 1, more);
            }

            public byte[] Done(byte mark)
            {
                if (count > 0) all.Add((byte)waiting);
                all.Insert(0, mark);
                return all.ToArray();
            }
        }

        /// <summary>The same as on the server, letter by letter.</summary>
        private static readonly byte[] Usual = Encoding.ASCII.GetBytes("cavalry\":{\"=\":3},\"rangedcav\":{\"=\":9},\"rangedsiege\":{\"=\":3},\"soldier\":{\"=\":19},\"supplywagon\":{\"=\":4}}}45,\"revision\":7,\"mark\":\",\"change\":{\"~\":"
            + "{\"village\":{\"~\":{\"resources\":{\"~\":{\"oil\":{\"=\":86ace\":32,\"name\":\"Town 1008\",\"score\":8,\"mine\":false},{\"place\":33,\"name\":\"Town 379\",\"score\":8,\""
            + "mine\":false},{\"place\":34,\"name\":\"75}}}}},\"voyages\":{\"~\":{\"0\":{\"~\":{\"startedAt\":{\"=\":179844279164},\"got:gold\":{\"=\":65eneral\":{\"=\":\"napoleon\"}"
            + "}}}},\"goalsPaid\":{\"=\":[\"tourist\"]}}}}},\"sum\":\"}}ce\":9,\"name\":\"Town 841\",\"score\":8,\"mine\":false},{\"place\":10,\"name\":\"Town 1494\",\"score\":8,\"mi"
            + "ne\":false},{\"place\":11,\"name\":\"Town 1920\",\"score\":8,\"mine\":false},{\"place\":5,\"name\":\"Town 102\",\"score\":8,\"mine\":false},{\"place\":6,\"name\":\"To"
            + "wn 637\",\"score\":8,00000],[1,5,10,15,20]],\"counters\":{},\"mine\":{},\"points\":0,\"score\":0,\"pass\":false,\"alliance\":\"\",\"place\":0,\"group\":0,\"claime"
            + "d\":place\":16,\"name\":\"Town 1434\",\"score\":8,\"mine\":false},{\"place\":17,\"name\":\"Town 1681\",\"score\":8,\"mine\":false},{\"place\":18,\"name\"cavalry\":{\""
            + "=\":4},\"commando\":{\"=\":2},\"decoy\":{\"=\":1},\"demolition\":{\"=\":1},\"fighter\":{\"=\":1},\"firstaid\":{\"=\":1},\"73,\"revision\":31,\"mark\":\",\"change\":{\"~\":"
            + "{\"village\":{\"~\":{\"stock\":{\"~\":{\"archer\":{\"=\":20},\"a{\"answers\":[{\"id\":\",\"code\":\"ERA_REQUIRED\"}],\"town\":{\"serverTime\":1798442790699,\"revision\""
            + ":20}}ems\":{\"present\":1}},\"at\":0,\"until\":4102444800000}]\":\"Town 1081\",\"score\":8,\"mine\":false},{\"place\":19,\"name\":\"Town 55\",\"score\":8,\"mine\":f"
            + "alse},{\"place\":20,\"name\":\"Town 1801\",\"scTown 1753\",\"score\":8,\"mine\":false},{\"place\":35,\"name\":\"Town 1267\",\"score\":5,\"mine\":false}],\"alliance"
            + "s\":[{\"place\":1,\"name\":\"Lossaultrally\":{\"=\":1},\"barrage\":{\"=\":1},\"batteringram\":{\"=\":10},\"bazooka\":{\"=\":1},\"betrayal\":{\"=\":1},\"cavalry\":{\"=\":"
            + "4},\"commanplywagon\":{\"=\":5},\"t-bowman\":{\"=\":1},\"t-cataphract\":{\"=\":1},\"t-phalanx\":{\"=\":1},\"t-raider\":{\"=\":1}}},\"generals\":{\"~\":{\"alexanceRan"
            + "k\":0,\"given\":0,\"counts\":false,\"members\":0,\"ready\":0,\"players\":[{\"place\":1,\"name\":\"Town 1764\",\"score\":8,\"mine\":false},{\"pad 3\",\"score\":16,\"mi"
            + "ne\":false},{\"place\":2,\"name\":\"Load 1\",\"score\":16,\"mine\":false},{\"place\":3,\"name\":\"Load 27\",\"score\":16,\"mi88},\"got:food\":{\"=\":36400}}},\"build"
            + "ings\":{\"~\":{\"14\":{\"~\":{\"level\":{\"=\":2},\"since\":{\"=\":1798442788416,25,34],[10,25,50,80,120],[20,50,100,160,240]],\"counters\":{},\"mine\":{},\"poi"
            + "nts\":0,\"score\":0,\"pass\":false,\"alliance\":\"\",\"pla\":[],\"ready\":[]},{\"id\":2,\"event\":\"front\",\"phase\":\"countdown\",\"until\":1798485638000,\"startsAt"
            + "\":1798485638000,\"targets\":[[5,10,[{\"id\":1,\"from\":\"\",\"title\":\"Welcome to Astra\",\"text\":\"Your town is small today. Build Houses, look after yo"
            + "ur Farms and Carav\":{\"=\":1},\"lightsiege\":{\"=\":4},\"machinegun\":{\"=\":1},\"rangedcav\":{\"=\":10},\"rangedsiege\":{\"=\":4},\"recon\":{\"=\":1},\"sabotage\":"
            + "{\"=ans, and take one age after the other. Here is something to begin with.\",\"gift\":{\"share\":0,\"loot\":{\"crowns\":10},\"goods\":0,\"it8,\"mine\":fal"
            + "se},{\"place\":14,\"name\":\"Town 979\",\"score\":8,\"mine\":false},{\"place\":15,\"name\":\"Town 36\",\"score\":8,\"mine\":false},{\"{\"answers\":[{\"id\":\",\"code\":"
            + "\"NOT_ENOUGH\"}],\"town\":{\"serverTime\":17984427893{\"number\":743,\"phase\":\"active\",\"until\":1799625600000,\"triumph\":0,\"place\":0,\"rank\":0,\"alliance"
            + "\":\"\",\"allianceTriumph\":0,\"allian18}}},\"queues\":{\"~\":{\"barracks\":{\"~\":{\"batches\":{\"=\":[{\"item\":\"soldier\",\"count\":1,\"eachMs\":6560,\"paidEach\":{"
            + "\"food\":1,\"generals\":{\"~\":{\"joanofarc\":{\"~\":{\"restUntil\":{\"=\":0}}}}}}},\"openBattle\":{\"=\":0}}},\"sum\":\"}}1}}},\"buildings\":{\"~\":{\"163\":{\"~\":{\"si"
            + "nce\":{\"=\":1798442790696}}}}},\"stats\":{\"~\":{\"collected\":{\"=\":232{\"town\":{\"serverTime\":1798442790826,\"revision\":13,\"mark\":\",\"change\":{\"~\":{\"vi"
            + "llage\":{\"~\":{\"resources\":{\"~\":{\"gold\":{\"=\":192{\"requestId\":\"\",\"breakTreaty\":true,\"after\":{\"from\":,\"brief\":[,\"hash\":\"\"crowns\":true},{\"id\":\"\"t"
            + "ype\":\"raze\",\"building\":\",\"type\":\"cancel\",\"building\":\",\"type\":\"milestone\",\"target\":\"\",\"type\":\"learn\",\"target\":\"\",\"type\":\"study\",\"target\":\"\",\""
            + "type\":\"claim\",\"target\":\"\",\"type\":\"craft\",\"target\":\"\",\"type\":\"sail\",\"target\":\"\",\"type\":\"use\",\"target\":\"\",\"type\":\"plan\",\"target\":\"\",\"type\":\"fe"
            + "tch\",\"building\":\",\"type\":\"work\",\"building\":\",\"type\":\"finish\",\"building\":\",\"type\":\"speed\",\"building\":\",\"type\":\"move\",\"building\":\",\"x\":,\"y\":\","
            + "\"type\":\"place\",\"target\":\"tower\",\"x\":1,\"y\":2},{\"id\":\"\",\"type\":\"upgrade\",\"building\":\",\"type\":\"train\",\"target\":\"soldier\",\"building\":1,\"count\":}"
            + "],\"look\":{\"war\":true,\"news\":{\"actions\":[{\"id\":\"\",\"seq\":1,\"type\":\"collect\",\"building\":2},{\"id\":\"");
    }
}
