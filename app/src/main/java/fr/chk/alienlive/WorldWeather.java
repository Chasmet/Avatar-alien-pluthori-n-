package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import java.util.Random;

/**
 * Météo locale des mondes 11 à 40. Les coordonnées des lumières et des
 * sources de vapeur restent attachées à la photo. Les particules proches
 * se déplacent dans le champ de la caméra, y compris au format carré.
 */
final class WorldWeather {
    private static final String[] EFFECT={
        "Réacteurs","Tempête de sable","Impacts lunaires","Cendres","Poudrerie",
        "Embruns","Pluie néon","Pollens","Plasma","Sirocco",
        "Fumerolles","Geysers","Spores","Bruine","Alizés",
        "Poussière d’anneau","Gaz stellaires","Soufre","Scintillement","Mer de nuages",
        "Cascades","Aurores","Brume dorée","Mousson","Décollage",
        "Vapeur froide","Alerte","Courants","Orage","Cryogeysers"
    };
    private static final String[] PEAK={
        "Poussée orbitale","Mur de poussière","Pluie de micrométéorites","Éruption","Blizzard",
        "Grains violents","Averse électrique","Brumisation","Surcharge du cœur","Vague de sable",
        "Jets de vapeur","Panaches brûlants","Floraison nocturne","Pluie tropicale","Nuages d’altitude",
        "Essaim orbital","Vents stellaires","Éruption de soufre","Échos lumineux","Nuées ascendantes",
        "Rideaux d’écume","Activité polaire","Rafales en forêt","Pluies denses","Purge des moteurs",
        "Décompression","Balises de secours","Remous des profondeurs","Arcs électriques","Jets de glace"
    };
    // Ombrage, diffusion au soleil et lumière des particules.
    private static final int[][] PALETTES={
        {0x536e88,0xeaf9ff,0x63ddff},{0x8c3c21,0xffcb87,0xffb565},{0x59606a,0xf6f8ff,0xc5deff},
        {0x29242c,0xcf7254,0xff711e},{0x69899d,0xf2fcff,0xc6f5ff},{0x384356,0xd4eaf3,0xbedaff},
        {0x514469,0xbcdeee,0x77ddff},{0x426953,0xffefb5,0xd0ff85},{0x405e8d,0xd8fcff,0x4abaff},
        {0x9d542c,0xffcf82,0xffdb94},{0x3e4655,0xbcdae1,0x99eaff},{0x849399,0xfffce9,0xffdd9d},
        {0x362b6d,0x9efaf6,0x54f8ed},{0x547678,0xdbfaf5,0xc9f9ee},{0x70b0c1,0xfffbec,0xffe6bc},
        {0x79645c,0xffdfae,0xffcb8b},{0x82316d,0xffc7ba,0x9ebdff},{0x9b5631,0xffeba2,0xffac4c},
        {0x584e9f,0xcdf0ff,0x8feaff},{0x7087aa,0xfff6df,0xffcf88},{0x357383,0xf5ffff,0xc7faff},
        {0x315287,0x7affbc,0x58ffbc},{0x595c42,0xffecb2,0xffdc77},{0x597487,0xe9fafa,0xb5eaff},
        {0x636e82,0xf0f6ff,0xff8935},{0x386484,0xccf7ff,0x63dfff},{0x61444e,0xffb18a,0xff391e},
        {0x123467,0x57cde4,0x5beaff},{0x513267,0xca94fa,0xd898ff},{0x6988ab,0xe2fbff,0x75edff}
    };
    static String effect(int scene){
        return scene>=11 && scene<=40 ? EFFECT[scene-11] : "Immersif";
    }
    String label(int scene,int mode,long millis){
        if(scene<11||scene>40)return "";
        return pressure(scene,mode,millis)>.74f?PEAK[scene-11]:EFFECT[scene-11];
    }

    private static float unit(float x){return Math.max(0,Math.min(1,x));}
    private static float frac(float x){return x-(float)Math.floor(x);}
    private static float sin(double x){return (float)Math.sin(x);}
    private static float wave(double x){return .5f+.5f*sin(x);}
    private static float smooth(float x){x=unit(x);return x*x*(3-2*x);}
    private static float envelope(float x){return smooth(x*6)*smooth((1-x)*3);}
    private static float pressure(int scene,int mode,long millis){
        if(mode==1)return .14f;
        if(mode==2)return .47f;
        if(mode==3)return .69f;
        if(mode==4||mode==5)return 1f;
        int period=9000+(scene*1931)%9000;
        float phase=(millis%period)*(6.283185f/period)+scene*1.72f;
        return .25f+.75f*smooth(wave(phase+.38f*sin(phase*2)));
    }

    private final Paint mistPaint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dest=new RectF();
    private final float[] px=new float[160],py=new float[160],size=new float[160],speed=new float[160];
    private final Bitmap[] clouds=new Bitmap[2];
    private Bitmap halo,white,ray;
    private Canvas c;
    private boolean low;
    private int selected=-1,light,weather;
    private float w,h,span,left,top,iw,ih,t,power,storm,opacity,wind;
    WorldWeather(){
        Random rng=new Random(0xaccde1);
        for(int i=0;i<px.length;i++){
            px[i]=rng.nextFloat();py[i]=rng.nextFloat();
            size[i]=.23f+.77f*rng.nextFloat();speed[i]=.55f+.93f*rng.nextFloat();
        }
    }

    /** Carte de densité turbulente et relief par différences finies. Le
     * calcul utilise seulement deux petits champs partagés entre les décors. */
    private static final class Field {
        static final int N=160;
        static final int[][] V={volume(443),volume(727)};
        private static float curve(float t){return t*t*(3-2*t);}
        private static float mix(float a,float b,float q){return a+(b-a)*q;}
        private static int[] volume(int seed){
            Random random=new Random(seed);
            float[] z=new float[N*N];
            float gain=.73f;
            for(int step=68;step>=2;step/=2){
                int stride=N/step+3;
                float[] values=new float[stride*stride];
                for(int i=0;i<values.length;i++)values[i]=gain*(random.nextFloat()*2-1);
                for(int y=0;y<N;y++){
                    float v=curve((y%step)/(float)step);
                    for(int x=0;x<N;x++){
                        float u=curve((x%step)/(float)step);
                        int k=y/step*stride+x/step;
                        z[y*N+x]+=mix(mix(values[k],values[k+1],u),
                            mix(values[k+stride],values[k+stride+1],u),v);
                    }
                }
                gain*=.60f;
            }
            int[] map=new int[N*N];
            for(int y=1;y<N-1;y++)for(int x=1;x<N-1;x++){
                int k=y*N+x;
                float u=2f*x/N-1,v=2f*y/N-1;
                float thickness=1-u*u-v*v;
                float volume=smooth((.42f+.66f*z[k]-.48f*(u*u+v*v))*1.84f)*smooth(thickness*1.7f);
                float slope=(z[k-N]-z[k+N]+.61f*(z[k-1]-z[k+1]));
                float tone=unit(.64f-.31f*v-.29f*z[k]+slope*1.38f);
                map[k]=((int)(255*volume)<<24)|(int)(tone*255);
            }
            return map;
        }
    }
    private static Bitmap tint(int[] map,int shade,int sun){
        int[] pixels=new int[map.length];
        for(int i=0;i<map.length;i++){
            int t=map[i]&255,d=255-t;
            int r=((shade>>16)*d+(sun>>16)*t)/255;
            int g=(((shade>>8)&255)*d+((sun>>8)&255)*t)/255;
            int b=((shade&255)*d+(sun&255)*t)/255;
            pixels[i]=(map[i]&0xff000000)|(r<<16)|(g<<8)|b;
        }
        return Bitmap.createBitmap(pixels,Field.N,Field.N,Bitmap.Config.ARGB_8888);
    }
    private static Bitmap flare(int rgb){
        int n=96;
        int[] pixels=new int[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            float u=(x-47.5f)/47.5f,v=(y-47.5f)/47.5f,r2=u*u+v*v;
            float a=unit(1-r2);
            pixels[y*n+x]=rgb|((int)(255*a*a*a/(1+12*r2))<<24);
        }
        return Bitmap.createBitmap(pixels,n,n,Bitmap.Config.ARGB_8888);
    }
    private void prepare(int scene){
        if(selected==scene)return;
        int[] palette=PALETTES[scene-11];
        for(int i=0;i<2;i++)clouds[i]=tint(Field.V[i],palette[0],palette[1]);
        light=palette[2];halo=flare(light);
        if(white==null)white=flare(0xfffcf4);
        if(ray==null&&(scene==33||scene==38))ray=rays();
        selected=scene;
    }

    void draw(Canvas canvas,float width,float height,int scene,int mode,int intensity,boolean saver,long millis){
        draw(canvas,width,height,scene,mode,intensity,saver,millis,null);
    }
    void draw(Canvas canvas,float width,float height,int scene,int mode,int intensity,boolean saver,long millis,RectF image){
        if(scene<11||scene>40||intensity<=0||width<=0||height<=0)return;
        prepare(scene);
        w=width;h=height;span=Math.min(w,h);c=canvas;low=saver;
        if(image!=null){
            left=image.left;top=image.top;iw=image.right-left;ih=image.bottom-top;
        }else{
            iw=Math.max(w,h*.5f);ih=iw*2;
            left=(w-iw)*.5f;top=(h-ih)*.5f;
        }
        weather=mode;
        power=unit(intensity*.01f);
        t=millis*.001f;
        storm=pressure(scene,mode,millis);
        opacity=power*(.64f+.52f*storm);
        // Une vitesse modulée par une intégrale de sinus évite toute
        // téléportation de particules lors du passage d'une rafale.
        wind=t*(mode==1?.59f:mode>=4?1.46f:1)+.46f*sin(t*.71f+scene);
        switch(scene){
            case 11 -> cockpit();
            case 12 -> mars();
            case 13 -> moon();
            case 14 -> ash();
            case 15 -> iceCliff();
            case 16 -> ocean();
            case 17 -> skyline();
            case 18 -> garden();
            case 19 -> reactor();
            case 20 -> dunes();
            case 21 -> canyon();
            case 22 -> geysers();
            case 23 -> spores();
            case 24 -> shrine();
            case 25 -> lagoon();
            case 26 -> rings();
            case 27 -> orion();
            case 28 -> io();
            case 29 -> geode();
            case 30 -> ruins();
            case 31 -> falls();
            case 32 -> polar();
            case 33 -> forest();
            case 34 -> beach();
            case 35 -> launch();
            case 36 -> laboratory();
            case 37 -> emergency();
            case 38 -> deepSea();
            case 39 -> thunder();
            case 40 -> europa();
        }
        c=null;
    }

    private float sx(float x){return (left+iw*x)/w;}
    private float sy(float y){return (top+ih*y)/h;}
    private int count(int n){return low?(n+1)/2:n;}
    private static int alpha(float a){return (int)Math.min(255,Math.max(0,a));}
    private void stamp(Bitmap b,float x,float y,float sw,float sh,float strength){
        int a=alpha(strength*opacity);
        if(a==0||x+sw*.5f<0||y+sh*.5f<0||x-sw*.5f>1||y-sh*.5f>1)return;
        dest.set(w*(x-sw*.5f),h*(y-sh*.5f),w*(x+sw*.5f),h*(y+sh*.5f));
        mistPaint.setAlpha(a);
        c.drawBitmap(b,null,dest,mistPaint);
    }
    private void glow(float x,float y,float radius,float strength){
        stamp(halo,x,y,radius*span/w,radius*span/h,strength);
    }
    private void dot(float x,float y,float radius,int color,float strength){
        int a=alpha(strength*opacity);
        if(a==0||x<-.02f||x>1.02f||y<-.02f||y>1.02f)return;
        particlePaint.setColor(color|(a<<24));
        c.drawCircle(w*x,h*y,Math.max(.5f,span*radius),particlePaint);
    }
    private void line(float x,float y,float xx,float yy,float thick,int color,float strength){
        int a=alpha(strength*opacity);
        if(a==0)return;
        particlePaint.setStrokeWidth(Math.max(.6f,span*thick));
        particlePaint.setColor(color|(a<<24));
        c.drawLine(w*x,h*y,w*xx,h*yy,particlePaint);
    }
    /** Bancs de vapeur. La couche proche poursuit la couche plus lente. */
    private void bank(float horizon,float depth,float velocity,float strength,int n){
        if(weather==2)strength*=1.35f;
        for(int i=0;i<count(n);i++){
            int k=i+selected;
            float cycle=frac(wind*velocity*speed[k]*.56f+px[k]+i*.37f);
            float x=cycle*2-.5f;
            float y=horizon+depth*((py[k]-.5f)*.7f+.10f*sin(t*.9f+i));
            float width=.67f+.48f*size[k]+.09f*sin(t*.68f+i);
            float height=depth*(.48f+size[k]*.63f+.09f*sin(t*.72f+2*i));
            float a=strength*(.74f+.3f*py[k])*smooth(cycle*12)*smooth((1-cycle)*12);
            stamp(clouds[i&1],x,y,width,height,a);
        }
    }
    /** Flux issu d'un évent. La fumée enfle et dérive en s'éloignant. */
    private void plume(float x,float y,float drift,float rise,float diameter,float alpha,float rate){
        int n=low?3:6;
        for(int i=0;i<n;i++){
            float age=frac(t*rate+i/(float)n+px[i]*.05f);
            float size=diameter*(.22f+age);
            float u=x+drift*age*age+size*.22f*sin(t*1.37f+i);
            float v=y-rise*age;
            stamp(clouds[i&1],u,v,size,size*w/h*(.91f+.33f*py[i]),alpha*envelope(age));
        }
    }
    private void particles(int count,float dx,float dy,float radius,int color,float strength,boolean bright){
        for(int i=0;i<count(count);i++){
            float age=frac(py[i]+wind*speed[i]*(dy!=0?dy:dx)*.36f);
            float x=frac(px[i]+wind*dx*speed[i]+.024f*sin(t*speed[i]+i));
            float y=frac(py[i]+wind*dy*speed[i]+.017f*sin(t*1.1f+i*2));
            float a=strength*envelope(age)*(.35f+.65f*wave(i+t*2*speed[i]));
            float r=radius*size[i];
            if(bright&&i%3==0)glow(x,y,r*17,a*.72f);
            dot(x,y,r,color,a);
        }
    }
    private void beacon(float x,float y,float level,float radius){
        glow(x,y,radius,level);
        stamp(white,x,y,radius*.16f,radius*.04f,level);
        stamp(halo,x,y,radius*1.8f,radius*.032f,level*.50f);
    }

    private void cockpit(){
        // Balayage sur la verrière et dégazage depuis les deux consoles.
        float x=sx(.62f),y=sy(.374f);
        stamp(white,x,y,.96f,.065f,108+107*wave(t*1.2f));
        stamp(halo,sx(.5f+.29f*sin(t*.72f)),sy(.408f),.54f,.22f,114);
        for(int i=0;i<2;i++){
            float side=i==0?1:-1;
            float u=sx(i==0?.08f:.92f);
            float v=sy(.601f);
            plume(u,v,side*.11f,.29f,.30f,107+44*wave(t*1.25f+i*2),.37f);
            beacon(u,sy(.565f),64+148*wave(t*2.35f+i*2),.27f);
            beacon(sx(i==0?.24f:.76f),sy(.282f),60+110*wave(t*2.4f+i*2),.13f);
        }
        float f=frac(.8f+t*.20f);
        float ux=sx(.26f+.49f*f),uy=sy(.343f-.022f*f);
        line(ux-.036f,uy+.002f,ux,uy,.0015f,light,125*envelope(f));
        beacon(ux,uy,254*envelope(f),.06f);
        particles(29,.04f,-.046f,.002f,0xffefc6,104,false);
    }

    private void mars(){
        bank(.31f,.40f,-.11f,85,5);
        bank(.65f,.43f,-.30f,124,5);
        float x=.83f+.087f*sin(.55f*t);
        plume(x,.67f,-.13f,.46f,.29f,149,.4f);
        glow(sx(.85f),sy(.16f),.71f,72+87*wave(t*.92f));
        grit(.17f,-.52f,0xffdaae,85);
    }
    private void grit(float from,float speedX,int rgb,int n){
        for(int i=0;i<count(n);i++){
            float x=frac(px[i]+wind*speedX*speed[i]);
            float y=from+(1-from)*py[i]+.033f*sin(i+wind*3);
            float end=x+speedX*size[i]*.046f;
            line(x,y,end,y-.002f*size[i],size[i]*.002f,rgb,172*size[i]);
        }
    }
    private void moon(){
        // Le régolithe se déplace en trajectoires balistiques, jamais en
        // suspension. Les halos proviennent des optiques et de la Terre.
        glow(sx(.775f),sy(.209f),.38f,80+34*wave(t*.92f));
        for(int i=0;i<3;i++){
            float age=frac(t*(.14f+i*.022f)+.37f*i+.08f);
            float x=age*1.52f-.26f;
            float y=sy(.19f+.038f*i-.09f*age);
            float level=envelope(age)*238;
            for(int j=0;j<4;j++)line(x-j*.033f,y+j*.00195f*ih/h,
                x-(j+1)*.033f,y+(j+1)*.00195f*ih/h,.0015f,light,level*(.65f-j*.16f));
            glow(x,y,.070f,level);
            dot(x,y,.0028f,0xffffff,level);
        }
        for(int side=0;side<2;side++){
            float u=side==0?.115f:.88f,v=side==0?.56f:.67f;
            float age=frac(t*(side==0?.29f:.237f)+side*.38f+.025f);
            float flash=unit(1-age*4);
            stamp(white,u,v,.53f,.31f,255*flash*flash);
            for(int i=0;i<count(74);i++){
                float a=age*(1.15f+.5f*size[i]);
                if(a>1)continue;
                float x=u+(px[i]-.5f)*a*.69f;
                float y=v-.78f*py[i]*a*(1-a);
                dot(x,y,size[i]*.0023f,0xfff5e1,228*(1-a));
            }
        }
    }

    private void precipitation(float slant,int n,float strength){
        if(weather==1)return;
        float force=weather>=3?1:.27f+.73f*storm;
        for(int i=0;i<count(n);i++){
            float v=wind*speed[i];
            float x=frac(px[i]+slant*v+.027f*sin(t*2+i));
            float y=frac(py[i]+v*1.04f);
            float len=.009f+.044f*size[i]*size[i];
            line(x,y,x+slant*len,y+len,.0016f*size[i],0xe8f5ff,
                    strength*force*(.3f+.7f*size[i]));
        }
    }

    /** Un seul arc ramifié. Son trajet ne change qu'entre deux impulsions.
     * Le halo s'atténue pendant une seconde et aucune image ne devient blanche. */
    private void lightning(float x,float y,float end,float cadence,float level){
        if(weather==1)return;
        float clock=t*(weather==5?.39f:cadence)+.047f;
        int offset=31*((int)clock%4);
        float age=frac(clock);
        if(age>.38f)return;
        float charge=smooth(age*28)*smooth(1-age*2.7f);
        float fade=smooth(age*42)*smooth(1-age*7.7f);
        float strike=x+.2f*(px[offset]-.5f);
        glow(strike,y,.98f,level*charge*.79f);
        stamp(white,strike,y+end*.13f,.64f,Math.abs(end-y)*1.9f,level*charge*.5f);
        if(fade==0)return;
        float prevX=strike,prevY=y;
        for(int i=1;i<=29;i++){
            int k=i+offset;
            float frac=i/29f;
            float xx=strike+.06f*(px[k]-.5f)+.041f*sin(i*.36f)+.12f*frac*(strike>.5f?-1:1);
            float yy=y+(end-y)*frac;
            float a=level*fade*unit((1-frac)*5);
            line(prevX,prevY,xx,yy,.009f,light,a*.33f);
            line(prevX,prevY,xx,yy,.0026f,0xf5ffff,a);
            if(i%5==1){
                float xx2=xx+(py[k]-.5f)*.16f;
                line(xx,yy,xx2,yy+.018f,.0016f,0xfbfbff,a*.57f);
                line(xx2,yy+.018f,xx2+.02f,yy+.045f,.0009f,light,a*.37f);
            }
            prevX=xx;prevY=yy;
        }
    }

    /** Éclat directionnel projeté sur l'eau. */
    private void ripples(float horizon,float focus,float depth,int rgb,int n){
        if(horizon>=1)return;
        for(int i=0;i<count(n);i++){
            float g=frac(py[i]+t*speed[i]*.095f);
            float y=horizon+depth*g;
            float x=px[i]+.026f*sin(wind*speed[i]+2*i);
            float strength=unit(1.09f-Math.abs(x-focus)*2.1f);
            float flicker=wave(i+t*speed[i]*4.7f)*envelope(g);
            float len=(.003f+.032f*g)*flicker;
            line(x-len,y,x+len,y,.001f+g*.002f,rgb,
                 (.42f+.58f*strength)*209*flicker);
        }
    }
    private void spray(float x,float y,float radius,float height,int color,float strength){
        for(int i=0;i<count(42);i++){
            float age=frac(t*.92f*speed[i]+px[i]);
            float xx=x+radius*(py[i]-.5f)*age;
            float yy=y-age*(1-age)*4*height*size[i];
            dot(xx,yy,.0026f*size[i],color,envelope(age)*strength);
        }
    }
    private void billow(float x,float y,float drift,float rise,float width,float rate){
        float p=wave(t*rate+.3f);
        plume(x,y,drift,rise*(.42f+.58f*p),width,124+68*p,.62f);
        spray(x,y,width*1.5f,.66f*rise,0xe9f9ff,173*p);
    }
    private void ash(){
        float x=sx(.68f),y=sy(.311f);
        bank(.066f,.52f,-.11f,83,4);
        plume(x,y,.10f,.39f,.48f,147,.42f);
        glow(x,y,.85f,127+91*wave(t*3.4f));
        glow(sx(.4f),sy(.244f),.61f,199*wave(t*5.2f));
        spray(x,y,.52f,.21f,0xffd26c,230);
        particles(94,.055f,-.28f,.0033f,0xffcf6e,255,true);
    }
    private void iceCliff(){
        bank(.52f,.34f,.27f,117,6);
        plume(sx(.192f),sy(.19f),.31f,.19f,.43f,143,.62f);
        particles(132,.23f,.25f,.0039f,0xffffff,255,true);
        grit(.26f,.64f,0xf1fbff,49);
    }
    private void ocean(){
        bank(.12f,.4f,.12f,85,5);
        lightning(.74f,.088f,sy(.426f),.235f,245);
        billow(sx(.325f),sy(.543f),-.071f,.228f,.42f,2.4f);
        precipitation(-.41f,101,125);
        stamp(white,sx(.205f),sy(.345f),.49f,.31f,111*wave(t*1.31f));
    }
    private void skyline(){
        bank(sy(.38f),.22f,-.087f,77,4);
        plume(sx(.79f),sy(.628f),.05f,.24f,.27f,163,.45f);
        plume(sx(.16f),sy(.54f),.11f,.29f,.22f,129,.36f);
        beacon(sx(.83f),sy(.32f),115+100*wave(2.84f*t),.46f);
        if(storm>.66f)lightning(.53f,.01f,sy(.25f),.18f,207*smooth((storm-.66f)*4));
        ripples(sy(.657f),.73f,.32f,0x93f1ff,55);
        precipitation(-.105f,146,180);
    }
    private void garden(){
        stamp(white,sx(.69f+.11f*sin(t*.71f)),sy(.22f),1.25f,.77f,87+61*wave(t*1.7f));
        plume(sx(.13f),sy(.656f),.19f,.31f,.38f,103,.30f);
        bank(sy(.46f),.25f,-.18f,54,4);
        particles(79,.069f,.079f,.0035f,0xfff1b3,223,true);
        if(weather>=3||storm>.64f)precipitation(.04f,73,weather>=3?93:93*smooth((storm-.64f)*3));
    }
    private void reactor(){
        float u=t*2.29f;
        stamp(halo,sx(.50f),sy(.215f),1.58f,.33f,154+71*sin(t*3.65f));
        for(int i=0;i<3;i++){
            float angle=u+i*2.0944f;
            beacon(sx(.51f+.359f*sin(angle)),sy(.213f+.083f*sin(angle+1.57f)),235,.37f);
        }
        plume(sx(.881f),sy(.628f),.105f,.367f,.34f,152,.64f);
        plume(sx(.565f),sy(.728f),.072f,.21f,.19f,169,.47f);
        spray(sx(.83f),sy(.526f),.36f,.118f,0xffc15b,240*wave(2.1f*t));
    }
    private void dunes(){
        float u=sx(.26f),v=sy(.253f);
        stamp(white,u,v,1.48f,.093f,93+101*wave(t*.92f));
        glow(u,v,.79f,133*wave(t*1.34f));
        plume(sx(.66f),sy(.235f),.31f,.195f,.29f,146,.49f);
        bank(sy(.395f),.22f,.21f,94,5);
        bank(.77f,.24f,.39f,113,5);
        grit(.06f,.63f,0xffdfa9,91);
    }
    private void canyon(){
        bank(sy(.26f),.37f,.14f,93,4);
        plume(sx(.24f),sy(.57f),.19f,.44f,.53f,129,.32f);
        billow(sx(.645f),sy(.72f),.08f,.23f,.42f,2.66f);
        precipitation(.18f,77,118);
    }
    private void geysers(){
        float x=sx(.554f),y=sy(.423f);
        billow(x,y,.17f,.49f,.45f,1.93f);
        plume(sx(.24f),sy(.438f),.096f,.32f,.31f,127,.51f);
        plume(sx(.096f),sy(.39f),.17f,.16f,.24f,112,.54f);
        bank(sy(.36f),.26f,.12f,78,4);
        ripples(sy(.547f),.77f,.34f,0xffe6c6,52);
    }
    private void spores(){
        bank(.59f,.51f,-.096f,67,5);
        float lightX=sx(.33f),lightY=sy(.143f);
        stamp(white,lightX,lightY,.56f,.16f,52+73*wave(t*1.64f));
        glow(sx(.69f),sy(.421f),.63f,56+94*wave(t*2.29f));
        particles(86,-.035f,-.107f,.0052f,0xafffff,252,true);
        particles(39,.092f,-.059f,.0037f,0xe8fd7d,206,true);
    }
    private void shrine(){
        float surface=sy(.607f);
        stamp(white,sx(.68f+.11f*sin(.7f*t)),sy(.23f),.58f,.68f,109+55*wave(t*2.04f));
        bank(surface-.10f,.29f,.116f,88,4);
        float rainPower=weather>=3?1:storm;
        precipitation(.065f,83,125*rainPower);
        ripples(surface,.38f,.46f,0xf9ffc5,89);
        for(int i=0;i<count(27);i++){
            float age=frac(t*speed[i]*1.3f+py[i]);
            float x=px[i],y=surface+(1-surface)*py[i];
            float r=.054f*age;
            float power=163*(1-age)*rainPower;
            line(x-r,y,x+r,y,.0028f,0xdbffdd,power);
            line(x-r,y+.006f*age,x+r,y+.006f*age,.0013f,0xffffff,power*.76f);
        }
    }
    private void lagoon(){
        float surface=sy(.52f);
        bank(sy(.29f),.21f,-.123f,94,5);
        bank(surface-.026f,.15f,.18f,89,4);
        plume(sx(.039f),surface,.092f,.19f,.36f,139,.32f);
        ripples(surface,.31f,.48f,0xffdbc5,127);
        glow(sx(.18f),sy(.275f),.75f,101+63*sin(t*.87f));
        if(weather>=3)precipitation(.12f,96,124);
    }

    private void rings(){
        // Vitesses de révolution apparentes différentes selon l'anneau.
        for(int i=0;i<count(96);i++){
            float u=frac(px[i]+wind*speed[i]*(i%3==0?-.134f:.236f));
            float v=i%3==0?.21f*u-.035f:.562f-.14f*u;
            v+=(py[i]-.5f)*(i%3==0?.055f:.203f);
            float x=sx(u),y=sy(v),r=(.001f+.004f*size[i]*size[i]);
            dot(x,y,r,0x211d19,240);
            dot(x+r*.51f,y-r*.36f*w/h,r*.52f,0xffdbac,244*wave(i+t*2.7f));
        }
        stamp(white,sx(.49f+.42f*sin(t*.71f)),sy(.105f+.08f*sin(t*.71f)),.75f,.15f,148);
        for(int i=0;i<count(22);i++){
            float u=frac(px[i]+t*speed[i]*.139f);
            float v=py[i]+.11f*(.5f-u);
            float r=.007f+.019f*size[i];
            stamp(clouds[i&1],u,v,r*3.1f,r*2.4f*w/h,226);
            glow(u,v,.081f,147*wave(t*speed[i]*2.05f+i));
        }
    }

    private void orion(){
        bank(.19f,.43f,-.062f,68,4);
        bank(.72f,.60f,.083f,83,4);
        float x=sx(.445f),y=sy(.465f);
        stamp(white,x,y,1.52f,.098f,113+99*sin(t*1.72f));
        glow(x,y,1.02f,193*wave(t*1.8f));
        for(int i=0;i<count(63);i++){
            float a=frac(px[i]+t*.124f*speed[i]);
            float vx=sin(i*2.4f)*.82f,vy=sin(i*2.4f+1.57f)*.75f;
            float xx=x+vx*a*a,yy=y+vy*a*a;
            float amount=237*envelope(a);
            if(i%4==0)glow(xx,yy,.074f,amount);
            line(xx,yy,xx-vx*a*.022f,yy-vy*a*.022f,.0028f*a,0xfdf9ff,amount);
        }
    }

    private void io(){
        float z=sy(.559f);
        plume(sx(.356f),z,-.24f,.37f,.40f,164,.39f);
        plume(sx(.84f),z,-.12f,.29f,.22f,197,.50f);
        bank(z+.03f,.20f,-.208f,94,5);
        glow(sx(.597f),sy(.28f),.78f,49+73*wave(t*.92f));
        for(int i=0;i<count(62);i++){
            float x=frac(px[i]-t*speed[i]*.31f);
            float y=z-.236f*py[i]+.052f*sin(t*speed[i]+i);
            dot(x,y,.0027f*size[i],0xe8c69e,174*wave(t+i));
        }
    }

    private void geode(){
        bank(sy(.54f),.31f,.085f,85,4);
        for(int i=0;i<5;i++){
            float amount=smooth((wave(i*3+t*speed[i]*1.67f)-.43f)*2);
            float x=sx(i==0?.18f:i==1?.797f:i==2?.347f:i==3?.88f:.15f);
            float y=sy(i==0?.375f:i==1?.511f:i==2?.089f:i==3?.134f:.739f);
            beacon(x,y,238*amount,.47f);
            stamp(white,x,y,.027f,.265f,188*amount);
        }
        particles(48,.045f,-.092f,.003f,0xcdedff,210,true);
        ripples(sy(.64f),.42f,.31f,0xb8deff,37);
    }
    private void ruins(){
        float sunX=sx(.166f),sunY=sy(.287f);
        glow(sunX,sunY,.97f,121+85*sin(t*.9f));
        stamp(white,sunX,sunY,.95f,.094f,179);
        bank(sy(.102f),.21f,-.11f,81,4);
        bank(sy(.51f),.39f,.112f,154,6);
        plume(sx(.145f),sy(.76f),.19f,.33f,.71f,151,.21f);
        particles(27,.11f,-.064f,.002f,0xffdf98,158,false);
    }

    private void falls(){
        float x=sx(.316f),y=sy(.759f);
        for(int i=0;i<count(102);i++){
            float a=frac(py[i]+wind*speed[i]*.91f);
            float xx=x+(.32f*px[i]-.077f)*iw/w;
            float yy=sy(.277f+.45f*a*a);
            line(xx,yy,xx+.007f*a,yy+.072f*a,.006f*size[i],0xf3ffff,
                104*envelope(a)*size[i]);
        }
        plume(x+.14f,y,.17f,.26f,.49f,194,.49f);
        plume(sx(.88f),sy(.578f),-.094f,.19f,.23f,193,.47f);
        bank(sy(.67f),.31f,.173f,122,4);
        particles(39,.175f,.12f,.0029f,0xebffff,219,false);
    }

    private void polar(){
        for(int i=0,n=count(43);i<n;i++){
            float u=i/(float)(n-1);
            float shape=wave(6.7f*u+t*.89f+sin(t*.72f+u*5));
            float horizon=sy(.188f+.102f*shape+.022f*sin(14*u+.7f*t));
            float beam=.45f+.29f*wave(u*14+t*1.35f);
            float reach=(.22f+.081f*shape)*ih/h;
            stamp(halo,u,horizon-reach*.12f,low?.29f:.16f,reach*1.86f,
                    122*beam*wave(t*2.15f+u*20));
            stamp(halo,u,horizon,low?.21f:.15f,.118f*ih/h,101*beam);
        }
        stamp(halo,sx(.61f+.17f*sin(t*1.1)),sy(.67f),.75f,.39f,84);
        ripples(sy(.523f),.65f,.31f,light,59);
        particles(55,.057f,.112f,.0027f,0xe5faff,183,false);
    }

    /** Faisceaux irréguliers projetés dans les particules en suspension. */
    private static Bitmap rays(){
        int n=144;
        int[] pixels=new int[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            float u=x/(float)n,v=y/(float)n;
            float lateral=(u-.799f+.60f*v)/(.12f+.25f*v);
            float glimmer=.70f+.17f*sin(35*lateral)+.13f*sin(79*lateral+2);
            float a=unit(1-lateral*lateral)*smooth(1-lateral*lateral)*envelope(v);
            pixels[y*n+x]=(alpha(255*a*glimmer)<<24)|0xfffce4;
        }
        return Bitmap.createBitmap(pixels,n,n,Bitmap.Config.ARGB_8888);
    }
    private void forest(){
        float u=sx(.703f+.055f*sin(t*.91f));
        stamp(ray,u,sy(.342f),.65f,ih/h*.68f,123+75*wave(t*1.69f));
        stamp(ray,u-.21f,sy(.405f),.51f,ih/h*.71f,92+55*wave(t*.94f));
        bank(.625f,.36f,-.084f,83,5);
        glow(sx(.90f),sy(.081f),.93f,81+99*wave(t*1.41f));
        particles(89,-.055f,.084f,.0033f,0xffedb5,210,true);
    }
    private void beach(){
        float y=sy(.526f);
        bank(sy(.211f),.34f,.134f,132,5);
        bank(sy(.383f),.15f,.098f,82,4);
        ripples(y,.36f,.42f,0xe5ffff,117);
        for(int k=0;k<count(52);k++){
            float u=k/(float)count(52);
            float x=sx(u);
            float level=wave(t*2.24f+.91f*u);
            float yy=sy(.86f-.22f*u+.022f*level+.006f*sin(t*3+u*11));
            stamp(white,x,yy,low?.23f:.142f,.081f,147*level);
        }
        if(weather>=3||storm>.68f){
            precipitation(-.22f,146,weather>=3?177:177*smooth((storm-.68f)*4));
            lightning(.46f,sy(.077f),sy(.413f),.19f,151*smooth((storm-.68f)*4));
        }
    }
    private void launch(){
        float pulse=wave(t*1.3f);
        plume(sx(.456f),sy(.68f),.25f,.31f,.41f,138+72*pulse,.49f);
        plume(sx(.116f),sy(.588f),-.153f,.24f,.39f,180,.51f);
        plume(sx(.328f),sy(.366f),.211f,.22f,.33f,139,.37f);
        float x=sx(.355f),y=sy(.67f);
        glow(x,y,.76f,113+106*wave(t*3.4f));
        stamp(halo,x,y+.14f,.22f,.51f,59+76*pulse);
        beacon(sx(.788f),sy(.069f),67+149*wave(t*2.45f),.41f);
        particles(31,.062f,-.109f,.0022f,0xffceab,142,false);
    }

    private void bubbles(float left,float right,float start,float end,int n,float scale){
        for(int i=0;i<count(n);i++){
            float a=frac(t*.23f*speed[i]+py[i]);
            float u=left+(right-left)*px[i]+.009f*sin(t*4.5f+i);
            float x=sx(u),y=sy(start+(end-start)*a);
            float r=.0077f*scale*size[i];
            float bright=234*envelope(a)*(.65f+.35f*sin(t*4.93f+i));
            dot(x,y,r,0xc0eafa,.48f*bright);
            dot(x,y,r*.79f,0x184662,.52f*bright);
            dot(x-r*.36f,y-r*.41f*w/h,r*.37f,0xfbffff,bright);
        }
    }
    private void laboratory(){
        bubbles(.066f,.352f,.58f,.21f,37,1);
        bubbles(.464f,.53f,.56f,.336f,16,.65f);
        glow(sx(.19f),sy(.601f),.73f,108+95*wave(t*2.25f));
        plume(sx(.269f),sy(.76f),.173f,.18f,.42f,151,.37f);
        bank(.848f,.291f,.18f,96,6);
        beacon(sx(.919f),sy(.433f),86+108*wave(t*1.57f),.32f);
    }
    private void emergency(){
        float on=smooth(wave(t*2.98f));
        float x=sx(.816f),y=sy(.223f);
        plume(x,y,-.211f,.249f,.385f,151,.43f);
        plume(sx(.801f),sy(.344f),-.234f,-.11f,.36f,108,.286f);
        for(int i=0;i<count(48);i++){
            float a=frac(t*speed[i]*.95f+py[i]);
            float vx=(px[i]-.65f)*.41f;
            float xx=x+vx*a,yy=y+.331f*a*a-.121f*a*size[i];
            line(xx,yy,xx-vx*.042f,yy-.026f*a,.0019f,0xffd095,244*envelope(a)*on);
        }
        glow(x,y,.51f,112+141*on);
        beacon(sx(.646f),sy(.071f),76+142*on,.83f);
        beacon(sx(.104f),sy(.268f),227*(1-on),.69f);
        stamp(halo,sx(.392f),sy(.841f),.92f,.33f,67+93*on);
        bank(.702f,.26f,.13f,59,3);
    }

    private void deepSea(){
        float x=sx(.56f+.092f*sin(t*.71f));
        stamp(ray,x,sy(.27f),.72f,.81f,117+78*sin(t*1.21f));
        stamp(ray,x+.127f,sy(.32f),.53f,.95f,74+72*sin(t*.84f));
        glow(sx(.386f),sy(.105f),.62f,205*wave(t*2.88f));
        glow(sx(.775f),sy(.322f),.38f,211*wave(t*1.94f));
        bubbles(.065f,.224f,.79f,.067f,23,1.31f);
        bubbles(.65f,.91f,.93f,.14f,18,1.09f);
        particles(48,.065f,-.11f,.0036f,0x6deaff,182,true);
        bank(sy(.766f),.37f,.101f,54,4);
    }

    private void thunder(){
        bank(sy(.198f),.44f,-.184f,127,7);
        float sky=sy(.049f),ridge=sy(.473f);
        lightning(.245f,sky,ridge,.247f,246);
        if(storm>.44f)lightning(.815f,sy(.243f),sy(.54f),.149f,187*smooth(3*(storm-.44f)));
        glow(sx(.16f),sy(.278f),1.08f,178*smooth(wave(t*2.16f)));
        precipitation(-.166f,99,127);
        ripples(sy(.788f),.21f,.206f,light,37);
    }
    private void europa(){
        float bottom=sy(.301f);
        // Les jets de glace retombent autour des fractures, sans nuages
        // atmosphériques ni précipitations dans le ciel d'Europe.
        for(int i=0;i<3;i++){
            float x=sx(i==0?.74f:i==1?.44f:.17f),p=wave(i*2.14f+t*1.77f);
            float rise=ih/h*(.085f+.093f*p)*(i==0?1:.63f);
            plume(x,bottom,.079f,rise,.187f,108+107*p,.58f);
            spray(x,bottom,.25f,rise*.89f,0xeefaff,114+92*p);
        }
        glow(sx(.144f),sy(.132f),.69f,89*wave(t*1.28f));
        glow(sx(.392f),sy(.56f),.65f,48+71*wave(t*2.25f));
        spray(sx(.378f),sy(.564f),.45f,.114f,0xe1f6ff,191);
    }
}
